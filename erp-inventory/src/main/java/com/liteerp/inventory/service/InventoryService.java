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
import java.time.LocalDateTime;
import java.util.ArrayList;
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
            BigDecimal inCost = cmd.getUnitCost() == null ? BigDecimal.ZERO : cmd.getUnitCost();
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
        txnMapper.insert(txn);

        log.info("库存变动 docNo={} material={} {} {} -> {}", cmd.getDocNo(), material.getCode(),
                bizType.getLabel(), before, after);
        return new StockChangeResult(stock.getId(), unitCost, amount, after);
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
            wrapper.and(w -> w.like("doc_no", kw).or().like("material_name", kw).or().like("material_code", kw));
        }
        wrapper.orderByDesc("created_at");
        return PageResult.of(txnMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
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
        java.time.LocalDate monthStart = java.time.LocalDate.now().withDayOfMonth(1);
        result.put("purchaseMonth", queryScalar("""
                select coalesce(sum(total_amount),0) from pur_order
                where deleted = 0 and status in ('CONFIRMED','CLOSED') and tenant_id = ?
                  and order_date >= ?
                """, tenantId, monthStart));
        result.put("salesMonth", queryScalar("""
                select coalesce(sum(total_amount),0) from sal_order
                where deleted = 0 and status in ('CONFIRMED','CLOSED') and tenant_id = ?
                  and order_date >= ?
                """, tenantId, monthStart));
        result.put("receivable", queryScalar("""
                select coalesce(sum(balance),0) from fin_ar_ap
                where deleted = 0 and type = 'AR' and status <> 'SETTLED' and tenant_id = ?
                """, tenantId));
        result.put("payable", queryScalar("""
                select coalesce(sum(balance),0) from fin_ar_ap
                where deleted = 0 and type = 'AP' and status <> 'SETTLED' and tenant_id = ?
                """, tenantId));
        return result;
    }

    private BigDecimal queryScalar(String sql, Object... args) {
        BigDecimal value = jdbcTemplate.queryForObject(sql, BigDecimal.class, args);
        return value == null ? BigDecimal.ZERO : value;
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