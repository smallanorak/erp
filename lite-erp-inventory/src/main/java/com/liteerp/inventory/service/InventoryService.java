package com.liteerp.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.context.TenantContext;
import com.liteerp.common.enums.BizType;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.inventory.dto.StockChangeCommand;
import com.liteerp.inventory.dto.StockChangeResult;
import com.liteerp.inventory.entity.InvStock;
import com.liteerp.inventory.entity.InvTxn;
import com.liteerp.inventory.mapper.InvStockMapper;
import com.liteerp.inventory.mapper.InvTxnMapper;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.mapper.MdMaterialMapper;
import com.liteerp.masterdata.mapper.MdWarehouseMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 库存服务 —— 全系统库存变动的唯一入口。
 *
 * <p>三条铁律：</p>
 * <ol>
 *   <li>任何模块都不能直接 update inv_stock，必须走 {@link #changeStock}；</li>
 *   <li>先 {@code select ... for update} 锁行再改，杜绝并发超卖；</li>
 *   <li>每次变动都落 inv_txn，流水即账，可回放。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryService {

    private final InvStockMapper stockMapper;
    private final InvTxnMapper txnMapper;
    private final MdMaterialMapper materialMapper;
    private final MdWarehouseMapper warehouseMapper;
    private final JdbcTemplate jdbcTemplate;
    private final com.liteerp.common.util.DocNoGenerator docNoGenerator;

    /**
     * 执行一次库存变动。
     */
    @Transactional(rollbackFor = Exception.class)
    public StockChangeResult changeStock(StockChangeCommand cmd) {
        if (cmd.getQty() == null || cmd.getQty().signum() <= 0) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "变动数量必须大于 0");
        }
        BizType bizType = cmd.getBizType();
        if (bizType == null || bizType.getDirection() == 0) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "不支持的业务类型");
        }

        MdMaterial material = materialMapper.selectById(cmd.getMaterialId());
        if (material == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "物料不存在");
        }
        MdWarehouse warehouse = warehouseMapper.selectById(cmd.getWarehouseId());
        if (warehouse == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "仓库不存在");
        }

        InvStock stock = lockOrCreate(material, warehouse);
        BigDecimal before = stock.getQty() == null ? BigDecimal.ZERO : stock.getQty();
        int direction = bizType.getDirection();
        BigDecimal changeQty = direction > 0 ? cmd.getQty() : cmd.getQty().negate();
        BigDecimal after = before.add(changeQty);

        // 批次校验：启用批次管理的物料，入出都必须说清是哪一批。
        // 出库还要单独核对该批次自己的余量——总库存够不代表这一批够，
        // 否则账上从 A 批出 100 件、实际发的是 B 批，追溯就断了。
        String batchNo = cmd.getBatchNo() == null ? null : cmd.getBatchNo().trim();
        if (batchNo != null && batchNo.isEmpty()) {
            batchNo = null;
        }
        boolean batchManaged = material.getBatchManaged() != null && material.getBatchManaged() == 1;
        if (batchManaged && batchNo == null) {
            throw BizException.of(ErrorCode.PARAM_ERROR,
                    material.getName() + " 启用了批次管理，必须指定批次号");
        }
        if (batchManaged && direction < 0) {
            BigDecimal batchQty = batchQtyOf(warehouse.getId(), material.getId(), batchNo);
            if (batchQty.compareTo(cmd.getQty()) < 0) {
                throw BizException.of(ErrorCode.STOCK_NOT_ENOUGH,
                        String.format("%s 批次【%s】在【%s】余量 %s，不足 %s",
                                material.getName(), batchNo, warehouse.getName(),
                                batchQty.stripTrailingZeros().toPlainString(),
                                cmd.getQty().stripTrailingZeros().toPlainString()));
            }
        }

        if (after.signum() < 0) {
            throw BizException.of(ErrorCode.STOCK_NOT_ENOUGH,
                    String.format("%s 在【%s】现有库存 %s，不足 %s",
                            material.getName(), warehouse.getName(),
                            before.stripTrailingZeros().toPlainString(),
                            cmd.getQty().stripTrailingZeros().toPlainString()));
        }

        BigDecimal unitCost;
        BigDecimal amount;
        if (direction > 0) {
            // 红冲等入库单据如果没带成本，不能按 0 计：
            // 否则会把库存金额越冲越少，实物库存与账面金额不一致。
            // 缺少成本时按当前移动平均价回补，是唯一能保持金额守恒的取法。
            BigDecimal inCost;
            if (cmd.getUnitCost() != null) {
                inCost = cmd.getUnitCost();
            } else {
                inCost = nvl(stock.getAvgCost());
                if (inCost.signum() == 0 && !BizType.STOCK_INIT.equals(bizType)) {
                    log.warn("入库未带成本且当前无平均价，按 0 记账 docNo={} bizType={}",
                            cmd.getDocNo(), bizType);
                }
            }
            amount = cmd.getQty().multiply(inCost).setScale(2, RoundingMode.HALF_UP);
            BigDecimal oldAmount = before.multiply(nvl(stock.getAvgCost()));
            BigDecimal totalQty = before.add(cmd.getQty());
            BigDecimal newAvg = totalQty.signum() == 0 ? inCost
                    : oldAmount.add(cmd.getQty().multiply(inCost))
                    .divide(totalQty, 4, RoundingMode.HALF_UP);
            stock.setAvgCost(newAvg);
            unitCost = inCost.setScale(4, RoundingMode.HALF_UP);
        } else {
            unitCost = nvl(stock.getAvgCost());
            amount = cmd.getQty().multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
        }

        stock.setQty(after);
        stock.setLastTxnAt(LocalDateTime.now());
        stockMapper.updateById(stock);

        InvTxn txn = new InvTxn();
        txn.setDocNo(cmd.getDocNo());
        txn.setBizType(bizType.name());
        txn.setDirection(direction);
        txn.setWarehouseId(warehouse.getId());
        txn.setWarehouseName(warehouse.getName());
        txn.setMaterialId(material.getId());
        txn.setMaterialCode(material.getCode());
        txn.setMaterialName(material.getName());
        txn.setUnitName(material.getUnitName());
        txn.setQty(cmd.getQty());
        txn.setBeforeQty(before);
        txn.setAfterQty(after);
        txn.setUnitCost(unitCost);
        txn.setAmount(amount);
        txn.setRefType(cmd.getRefType());
        txn.setRefId(cmd.getRefId());
        txn.setRemark(cmd.getRemark());
        txn.setBatchNo(batchNo);
        // 效期：优先用调用方给的生产/到期日；只给生产日则按物料保质期推算；
        // 只给保质期则按入库日推算。三者都没有就不记效期——不猜。
        java.time.LocalDate productionDate = cmd.getProductionDate();
        java.time.LocalDate expiryDate = cmd.getExpiryDate();
        if (expiryDate == null && productionDate != null && material.getShelfLifeDays() != null
                && material.getShelfLifeDays() > 0) {
            expiryDate = productionDate.plusDays(material.getShelfLifeDays());
        }
        if (expiryDate == null && productionDate == null && material.getShelfLifeDays() != null
                && material.getShelfLifeDays() > 0 && direction > 0) {
            productionDate = java.time.LocalDate.now();
            expiryDate = productionDate.plusDays(material.getShelfLifeDays());
        }
        txn.setProductionDate(productionDate);
        txn.setExpiryDate(expiryDate);
        txnMapper.insert(txn);

        log.info("库存变动 docNo={} material={} {} {} -> {}", cmd.getDocNo(), material.getCode(),
                bizType.getLabel(), before, after);
        return new StockChangeResult(stock.getId(), unitCost, amount, after);
    }

    /**
     * 期初库存导入。
     *
     * <p>三条约束，都是为了保账：</p>
     * <ol>
     *   <li>只允许对"当前无库存"的仓库×物料建账，已有库存要走库存调整，避免把期初当调整用；</li>
     *   <li>同一文件里同一仓库同一物料不能出现两次（否则均价会被算两遍）；</li>
     *   <li>全量校验通过才写入，任何一行有错整批不动。</li>
     * </ol>
     */
    @Transactional(rollbackFor = Exception.class)
    public com.liteerp.common.api.ImportResult importInitStock(java.io.InputStream in) {
        List<com.liteerp.framework.excel.ExcelUtils.ExcelRow> rows;
        try {
            rows = com.liteerp.framework.excel.ExcelUtils.read(in);
        } catch (IllegalArgumentException e) {
            throw BizException.of(ErrorCode.PARAM_ERROR, e.getMessage());
        } catch (java.io.IOException e) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "文件读取失败，请确认是 .xlsx 格式且未加密");
        }
        if (rows.isEmpty()) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "文件里没有可导入的数据（从第 2 行开始填写）");
        }

        Map<String, MdWarehouse> warehouseByCode = new java.util.HashMap<>();
        for (MdWarehouse w : warehouseMapper.selectList(null)) {
            warehouseByCode.putIfAbsent(w.getCode(), w);
        }
        Map<String, MdMaterial> materialByCode = new java.util.HashMap<>();
        for (MdMaterial m : materialMapper.selectList(null)) {
            materialByCode.putIfAbsent(m.getCode(), m);
        }

        List<InitLine> lines = new ArrayList<>();
        List<com.liteerp.common.api.ImportResult.RowError> errors = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();

        for (com.liteerp.framework.excel.ExcelUtils.ExcelRow row : rows) {
            try {
                String whCode = cellRequired(row, "仓库编码");
                String matCode = cellRequired(row, "物料编码");
                BigDecimal qty = cellDecimal(row, "期初数量", true);
                BigDecimal cost = cellDecimal(row, "期初成本单价", true);
                if (qty.signum() <= 0) {
                    throw BizException.of(ErrorCode.PARAM_ERROR, "期初数量必须大于 0");
                }
                if (cost.signum() < 0) {
                    throw BizException.of(ErrorCode.PARAM_ERROR, "期初成本单价不能为负数");
                }
                MdWarehouse warehouse = warehouseByCode.get(whCode);
                if (warehouse == null) {
                    throw BizException.of(ErrorCode.PARAM_ERROR, "仓库编码 " + whCode + " 不存在");
                }
                MdMaterial material = materialByCode.get(matCode);
                if (material == null) {
                    throw BizException.of(ErrorCode.PARAM_ERROR, "物料编码 " + matCode + " 不存在");
                }
                if (!seen.add(whCode + "|" + matCode)) {
                    throw BizException.of(ErrorCode.PARAM_ERROR, "仓库[" + whCode + "]物料[" + matCode + "]在本文件中重复");
                }
                InvStock exist = stockMapper.selectOne(new QueryWrapper<InvStock>()
                        .eq("warehouse_id", warehouse.getId())
                        .eq("material_id", material.getId()));
                if (exist != null && exist.getQty() != null && exist.getQty().signum() > 0) {
                    throw BizException.of(ErrorCode.PARAM_ERROR,
                            "该物料在此仓库已有库存 " + exist.getQty().stripTrailingZeros().toPlainString()
                                    + "，期初建账只适用于无库存的商品");
                }
                lines.add(new InitLine(warehouse, material, qty, cost));
            } catch (BizException e) {
                errors.add(new com.liteerp.common.api.ImportResult.RowError(row.getRowNo(), e.getMessage()));
            }
        }
        if (!errors.isEmpty()) {
            return com.liteerp.common.api.ImportResult.rejected(rows.size(), errors);
        }

        String docNo = docNoGenerator.next("QC", null);
        for (InitLine line : lines) {
            changeStock(StockChangeCommand.builder()
                    .bizType(BizType.STOCK_INIT)
                    .docNo(docNo)
                    .warehouseId(line.warehouse().getId())
                    .materialId(line.material().getId())
                    .qty(line.qty())
                    .unitCost(line.cost())
                    .refType("STOCK_INIT")
                    .remark("期初建账导入")
                    .build());
        }
        log.info("期初库存导入完成 docNo={} 行数={}", docNo, lines.size());
        return com.liteerp.common.api.ImportResult.committed(rows.size(), lines.size());
    }

    /** 期初库存导入模板列 */
    public List<com.liteerp.framework.excel.ExcelUtils.Column> initTemplateColumns() {
        return List.of(
                new com.liteerp.framework.excel.ExcelUtils.Column("仓库编码", true, "必须是系统内已有仓库编码", "WH01"),
                new com.liteerp.framework.excel.ExcelUtils.Column("物料编码", true, "必须是系统内已有物料编码", "M-1001"),
                new com.liteerp.framework.excel.ExcelUtils.Column("期初数量", true, "大于 0", "100"),
                new com.liteerp.framework.excel.ExcelUtils.Column("期初成本单价", true, "用于计算库存金额与毛利，不能为空", "12.5"));
    }

    private String cellRequired(com.liteerp.framework.excel.ExcelUtils.ExcelRow row, String header) {
        String value = row.get(header);
        if (!StringUtils.hasText(value)) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」不能为空");
        }
        return value.trim();
    }

    private BigDecimal cellDecimal(com.liteerp.framework.excel.ExcelUtils.ExcelRow row,
                                   String header, boolean required) {
        String value = row.get(header);
        if (!StringUtils.hasText(value)) {
            if (required) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」不能为空");
            }
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」不是有效数字：" + value);
        }
    }

    private record InitLine(MdWarehouse warehouse, MdMaterial material, BigDecimal qty, BigDecimal cost) {
    }

    /**
     * 锁行；仓库 + 物料 首次出现时惰性建账。
     */
    private InvStock lockOrCreate(MdMaterial material, MdWarehouse warehouse) {
        InvStock stock = stockMapper.selectForUpdate(warehouse.getId(), material.getId());
        if (stock != null) {
            return stock;
        }
        InvStock fresh = new InvStock();
        fresh.setWarehouseId(warehouse.getId());
        fresh.setWarehouseName(warehouse.getName());
        fresh.setMaterialId(material.getId());
        fresh.setMaterialCode(material.getCode());
        fresh.setMaterialName(material.getName());
        fresh.setUnitName(material.getUnitName());
        fresh.setQty(BigDecimal.ZERO);
        fresh.setLockedQty(BigDecimal.ZERO);
        fresh.setAvgCost(BigDecimal.ZERO);
        try {
            stockMapper.insert(fresh);
        } catch (DuplicateKeyException e) {
            // 并发下别人刚建好，直接复用
            log.debug("库存记录并发创建，复用已有记录");
        }
        stock = stockMapper.selectForUpdate(warehouse.getId(), material.getId());
        if (stock == null) {
            throw BizException.of(ErrorCode.SYSTEM_ERROR, "库存记录初始化失败，请重试");
        }
        return stock;
    }

    public PageResult<StockRowVO> pageStock(StockQuery query) {
        QueryWrapper<InvStock> wrapper = new QueryWrapper<>();
        if (query.getWarehouseId() != null) {
            wrapper.eq("warehouse_id", query.getWarehouseId());
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("material_code", kw).or().like("material_name", kw));
        }
        if (Boolean.TRUE.equals(query.getOnlyPositive())) {
            wrapper.gt("qty", 0);
        }
        wrapper.orderByDesc("updated_at");
        Page<InvStock> page = stockMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper);

        List<Long> materialIds = page.getRecords().stream().map(InvStock::getMaterialId).toList();
        Map<Long, MdMaterial> materialMap = materialIds.isEmpty() ? Map.of()
                : materialMapper.selectBatchIds(materialIds).stream()
                .collect(Collectors.toMap(MdMaterial::getId, Function.identity()));

        return PageResult.of(page, stock -> {
            StockRowVO vo = new StockRowVO();
            vo.setId(stock.getId());
            vo.setWarehouseId(stock.getWarehouseId());
            vo.setWarehouseName(stock.getWarehouseName());
            vo.setMaterialId(stock.getMaterialId());
            vo.setMaterialCode(stock.getMaterialCode());
            vo.setMaterialName(stock.getMaterialName());
            vo.setUnitName(stock.getUnitName());
            vo.setQty(stock.getQty());
            vo.setAvgCost(stock.getAvgCost());
            vo.setAmount(nvl(stock.getQty()).multiply(nvl(stock.getAvgCost())).setScale(2, RoundingMode.HALF_UP));
            MdMaterial material = materialMap.get(stock.getMaterialId());
            BigDecimal safety = material == null ? BigDecimal.ZERO : nvl(material.getSafetyStock());
            vo.setSafetyStock(safety);
            vo.setWarning(safety.signum() > 0 && nvl(stock.getQty()).compareTo(safety) < 0);
            vo.setLastTxnAt(stock.getLastTxnAt());
            return vo;
        });
    }

    public PageResult<InvTxn> pageTxn(TxnQuery query) {
        QueryWrapper<InvTxn> wrapper = new QueryWrapper<>();
        if (query.getMaterialId() != null) {
            wrapper.eq("material_id", query.getMaterialId());
        }
        if (query.getWarehouseId() != null) {
            wrapper.eq("warehouse_id", query.getWarehouseId());
        }
        if (StringUtils.hasText(query.getBizType())) {
            wrapper.eq("biz_type", query.getBizType());
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("doc_no", kw).or().like("material_name", kw).or().like("material_code", kw)
                    .or().like("batch_no", kw));
        }
        wrapper.orderByDesc("created_at");
        return PageResult.of(txnMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    /**
     * 库存余额导出数据（不分页，上限 5 万行，够中小企业一次导完）。
     */
    public List<List<Object>> exportStockRows(StockQuery query) {
        QueryWrapper<InvStock> wrapper = new QueryWrapper<>();
        if (query.getWarehouseId() != null) {
            wrapper.eq("warehouse_id", query.getWarehouseId());
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("material_code", kw).or().like("material_name", kw));
        }
        if (Boolean.TRUE.equals(query.getOnlyPositive())) {
            wrapper.gt("qty", 0);
        }
        wrapper.orderByAsc("warehouse_name").orderByAsc("material_code").last("limit 50000");
        List<InvStock> list = stockMapper.selectList(wrapper);
        List<List<Object>> rows = new ArrayList<>();
        for (InvStock stock : list) {
            rows.add(List.of(
                    nvl(stock.getWarehouseName()), nvl(stock.getMaterialCode()), nvl(stock.getMaterialName()),
                    nvl(stock.getUnitName()), nvl(stock.getQty()), nvl(stock.getAvgCost()),
                    nvl(stock.getQty()).multiply(nvl(stock.getAvgCost())).setScale(2, RoundingMode.HALF_UP)));
        }
        return rows;
    }

    /**
     * 出入库流水导出数据。
     */
    public List<List<Object>> exportTxnRows(TxnQuery query) {
        QueryWrapper<InvTxn> wrapper = new QueryWrapper<>();
        if (query.getMaterialId() != null) {
            wrapper.eq("material_id", query.getMaterialId());
        }
        if (query.getWarehouseId() != null) {
            wrapper.eq("warehouse_id", query.getWarehouseId());
        }
        if (StringUtils.hasText(query.getBizType())) {
            wrapper.eq("biz_type", query.getBizType());
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("doc_no", kw).or().like("material_name", kw)
                    .or().like("material_code", kw).or().like("batch_no", kw));
        }
        wrapper.orderByDesc("created_at").last("limit 50000");
        List<InvTxn> list = txnMapper.selectList(wrapper);
        List<List<Object>> rows = new ArrayList<>();
        for (InvTxn txn : list) {
            rows.add(List.of(
                    nvl(txn.getDocNo()), nvl(txn.getBizType()), nvl(txn.getWarehouseName()),
                    nvl(txn.getMaterialCode()), nvl(txn.getMaterialName()), nvl(txn.getUnitName()),
                    nvl(txn.getBatchNo()), nvl(txn.getQty()), nvl(txn.getBeforeQty()),
                    nvl(txn.getAfterQty()), nvl(txn.getUnitCost()), nvl(txn.getAmount()),
                    txn.getCreatedAt() == null ? "" : txn.getCreatedAt()));
        }
        return rows;
    }

    private String nvl(String value) {
        return value == null ? "" : value;
    }

    /**
     * 低库存预警。用 JdbcTemplate 显式带 tenant_id，避免多表 join 被租户插件重复注入。
     */
    public List<StockWarningVO> warningList(int limit) {
        Long tenantId = TenantContext.getTenantId();
        String sql = """
                select s.material_id, s.material_code, s.material_name, s.warehouse_name,
                       s.qty, m.safety_stock, m.unit_name
                from inv_stock s
                join md_material m on m.id = s.material_id and m.tenant_id = s.tenant_id and m.deleted = 0
                where s.tenant_id = ? and s.deleted = 0
                  and m.safety_stock > 0 and s.qty < m.safety_stock
                order by (m.safety_stock - s.qty) desc
                limit ?
                """;
        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            StockWarningVO vo = new StockWarningVO();
            vo.setMaterialId(rs.getLong("material_id"));
            vo.setMaterialCode(rs.getString("material_code"));
            vo.setMaterialName(rs.getString("material_name"));
            vo.setUnitName(rs.getString("unit_name"));
            vo.setWarehouseName(rs.getString("warehouse_name"));
            vo.setQty(rs.getBigDecimal("qty"));
            vo.setSafetyStock(rs.getBigDecimal("safety_stock"));
            return vo;
        }, tenantId == null ? 0L : tenantId, limit);
    }

    /**
     * 首页看板指标。
     */
    public Map<String, Object> summary() {
        Long tenantId = TenantContext.getTenantId() == null ? 0L : TenantContext.getTenantId();
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("stockQty", queryScalar("select coalesce(sum(qty),0) from inv_stock where deleted = 0 and tenant_id = ?", tenantId));
        result.put("stockAmount", queryScalar("select coalesce(sum(qty * avg_cost),0) from inv_stock where deleted = 0 and tenant_id = ?", tenantId));
        result.put("materialCount", queryScalar("select count(1) from md_material where deleted = 0 and status = 1 and tenant_id = ?", tenantId));
        result.put("warningCount", queryScalar("""
                select count(1) from inv_stock s join md_material m on m.id = s.material_id and m.tenant_id = s.tenant_id
                where s.deleted = 0 and m.deleted = 0 and m.safety_stock > 0 and s.qty < m.safety_stock and s.tenant_id = ?
                """, tenantId));
        // 本月 / 上月同期口径：自然月整月，不为未来日期留口子
        LocalDate monthStart = LocalDate.now().withDayOfMonth(1);
        LocalDate nextMonthStart = monthStart.plusMonths(1);
        LocalDate prevMonthStart = monthStart.minusMonths(1);
        result.put("purchaseMonth", orderAmount("pur_order", tenantId, monthStart, nextMonthStart));
        result.put("purchasePrevMonth", orderAmount("pur_order", tenantId, prevMonthStart, monthStart));
        result.put("salesMonth", orderAmount("sal_order", tenantId, monthStart, nextMonthStart));
        result.put("salesPrevMonth", orderAmount("sal_order", tenantId, prevMonthStart, monthStart));
        result.put("receivable", queryScalar("""
                select coalesce(sum(balance),0) from fin_ar_ap
                where deleted = 0 and type = 'AR' and status not in ('SETTLED','REVERSED') and tenant_id = ?
                """, tenantId));
        result.put("payable", queryScalar("""
                select coalesce(sum(balance),0) from fin_ar_ap
                where deleted = 0 and type = 'AP' and status not in ('SETTLED','REVERSED') and tenant_id = ?
                """, tenantId));
        return result;
    }

    private BigDecimal queryScalar(String sql, Object... args) {
        BigDecimal value = jdbcTemplate.queryForObject(sql, BigDecimal.class, args);
        return value == null ? BigDecimal.ZERO : value;
    }

    /**
     * 某张单据表在 [from, to) 区间内的已确认金额合计。
     *
     * <p>表名由调用方传入常量（pur_order / sal_order），不接受外部输入，不做拼接转义。</p>
     */
    private BigDecimal orderAmount(String table, Long tenantId, LocalDate from, LocalDate to) {
        return queryScalar("select coalesce(sum(total_amount),0) from " + table
                + " where deleted = 0 and status in ('CONFIRMED','CLOSED') and tenant_id = ?"
                + " and order_date >= ? and order_date < ?", tenantId, from, to);
    }

    /** 某批次在指定仓库的当前余量（流水聚合，非独立余额表） */
    private BigDecimal batchQtyOf(Long warehouseId, Long materialId, String batchNo) {
        return queryScalar("""
                select coalesce(sum(case when direction > 0 then qty else -qty end), 0)
                from inv_txn
                where tenant_id = ? and warehouse_id = ? and material_id = ? and batch_no = ? and deleted = 0
                """, TenantContext.getTenantId(), warehouseId, materialId, batchNo);
    }

    /**
     * 批次余量清单：按 (仓库, 物料, 批次) 聚合流水，只返回余量不为 0 的批次。
     * 已清零的批次不展示，但流水本身还在——要查历史某批的去向，走流水页。
     */
    public List<Map<String, Object>> batchStocks(Long materialId, Long warehouseId, String keyword) {
        StringBuilder sql = new StringBuilder("""
                select t.warehouse_id, t.warehouse_name, t.material_id, t.material_code,
                       t.material_name, t.unit_name, t.batch_no,
                       max(t.expiry_date) as expiry_date,
                       max(t.production_date) as production_date,
                       sum(case when t.direction > 0 then t.qty else -t.qty end) as balance
                from inv_txn t
                where t.tenant_id = ? and t.batch_no is not null and t.deleted = 0
                """);
        List<Object> args = new ArrayList<>();
        args.add(TenantContext.getTenantId());
        if (materialId != null) {
            sql.append(" and t.material_id = ? ");
            args.add(materialId);
        }
        if (warehouseId != null) {
            sql.append(" and t.warehouse_id = ? ");
            args.add(warehouseId);
        }
        if (StringUtils.hasText(keyword)) {
            sql.append(" and (t.batch_no like ? or t.material_code like ? or t.material_name like ?) ");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        sql.append("""
                 group by t.warehouse_id, t.warehouse_name, t.material_id, t.material_code,
                          t.material_name, t.unit_name, t.batch_no
                 having sum(case when t.direction > 0 then t.qty else -t.qty end) <> 0
                 order by t.material_code, t.batch_no
                """);
        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("warehouseId", rs.getLong("warehouse_id"));
            row.put("warehouseName", rs.getString("warehouse_name"));
            row.put("materialId", rs.getLong("material_id"));
            row.put("materialCode", rs.getString("material_code"));
            row.put("materialName", rs.getString("material_name"));
            row.put("unitName", rs.getString("unit_name"));
            row.put("batchNo", rs.getString("batch_no"));
            row.put("qty", rs.getBigDecimal("balance"));
            java.sql.Date expiry = rs.getDate("expiry_date");
            row.put("expiryDate", expiry == null ? null : expiry.toLocalDate().toString());
            java.sql.Date production = rs.getDate("production_date");
            row.put("productionDate", production == null ? null : production.toLocalDate().toString());
            // 剩余有效天数在 Java 里算，避免 H2 与 MySQL 的 datediff 方言差异。
            row.put("shelfDays", expiry == null ? null
                    : java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), expiry.toLocalDate()));
            return row;
        }, args.toArray());
    }

    /**
     * 临期/过期批次。days 为预警窗口（默认 30 天），返回余量不为 0 且到期日不晚于
     * 今天 + days 的批次——包括已经过期的（shelfDays 为负数）。
     */
    public List<Map<String, Object>> expiringBatches(int days) {
        int window = days <= 0 ? 30 : days;
        return batchStocks(null, null, null).stream()
                .filter(row -> row.get("expiryDate") != null)
                .filter(row -> {
                    Object shelf = row.get("shelfDays");
                    return shelf instanceof Long value && value <= window;
                })
                .sorted((a, b) -> Long.compare(
                        (Long) a.get("shelfDays"), (Long) b.get("shelfDays")))
                .toList();
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /** 库存列表行视图 */
    @lombok.Data
    public static class StockRowVO {
        private Long id;
        private Long warehouseId;
        private String warehouseName;
        private Long materialId;
        private String materialCode;
        private String materialName;
        private String unitName;
        private BigDecimal qty;
        private BigDecimal avgCost;
        private BigDecimal amount;
        private BigDecimal safetyStock;
        private Boolean warning;
        private LocalDateTime lastTxnAt;
    }

    /** 库存预警视图 */
    @lombok.Data
    public static class StockWarningVO {
        private Long materialId;
        private String materialCode;
        private String materialName;
        private String unitName;
        private String warehouseName;
        private BigDecimal qty;
        private BigDecimal safetyStock;
    }

    /** 库存查询条件 */
    @lombok.Data
    @lombok.EqualsAndHashCode(callSuper = true)
    public static class StockQuery extends PageQuery {
        private Long warehouseId;
        private Boolean onlyPositive;
    }

    /** 流水查询条件 */
    @lombok.Data
    @lombok.EqualsAndHashCode(callSuper = true)
    public static class TxnQuery extends PageQuery {
        private Long materialId;
        private Long warehouseId;
        private String bizType;
    }
}