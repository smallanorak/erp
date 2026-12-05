package com.liteerp.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.enums.BizType;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.common.util.DocNoGenerator;
import com.liteerp.inventory.dto.AdjustmentRequest;
import com.liteerp.inventory.dto.StockChangeCommand;
import com.liteerp.inventory.dto.StockChangeResult;
import com.liteerp.inventory.entity.InvAdjustment;
import com.liteerp.inventory.entity.InvAdjustmentItem;
import com.liteerp.inventory.mapper.InvAdjustmentItemMapper;
import com.liteerp.inventory.mapper.InvAdjustmentMapper;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.mapper.MdMaterialMapper;
import com.liteerp.masterdata.mapper.MdWarehouseMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 库存调整单：盘盈 / 盘亏。
 *
 * <p>定位：期初建账之外唯一合法的在库修正入口。盘点差异、报损、样品领用、赠送
 * 都走这里，而不是靠红冲业务单据绕道——绕道会让单据链路失真。</p>
 *
 * <p>成本规则（会计红线）：</p>
 * <ul>
 *   <li>盘盈：入账单价由操作人指定（默认取物料参考进价）；库存金额增加 = 数量 × 单价。</li>
 *   <li>盘亏：单价不许手工填，一律按当前移动加权平均成本结转。允许手填就等于允许操纵利润。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AdjustmentService {

    private static final String PROFIT = "PROFIT";
    private static final String LOSS = "LOSS";

    private final InvAdjustmentMapper adjustmentMapper;
    private final InvAdjustmentItemMapper itemMapper;
    private final InventoryService inventoryService;
    private final MdMaterialMapper materialMapper;
    private final MdWarehouseMapper warehouseMapper;
    private final DocNoGenerator docNoGenerator;

    @Transactional(rollbackFor = Exception.class)
    public Long create(AdjustmentRequest request) {
        String type = request.getAdjustType();
        if (!PROFIT.equals(type) && !LOSS.equals(type)) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "调整类型只能是 PROFIT（盘盈）或 LOSS（盘亏）");
        }
        if (!StringUtils.hasText(request.getReason())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "必须填写调整原因：说不清原因的调整就是账外账");
        }
        MdWarehouse warehouse = warehouseMapper.selectById(request.getWarehouseId());
        if (warehouse == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "仓库不存在");
        }

        InvAdjustment adj = new InvAdjustment();
        adj.setDocNo(docNoGenerator.next(PROFIT.equals(type) ? "PY" : "PK"));
        adj.setAdjustType(type);
        adj.setWarehouseId(warehouse.getId());
        adj.setWarehouseName(warehouse.getName());
        adj.setAdjustDate(request.getAdjustDate() == null ? LocalDate.now() : request.getAdjustDate());
        adj.setReason(request.getReason().trim());
        adj.setTotalQty(BigDecimal.ZERO);
        adj.setTotalAmount(BigDecimal.ZERO);
        adj.setStatus("DRAFT");
        adj.setRemark(request.getRemark());
        adjustmentMapper.insert(adj);

        Set<Long> seen = new HashSet<>();
        for (AdjustmentRequest.Item reqItem : request.getItems()) {
            if (reqItem.getQty() == null || reqItem.getQty().signum() <= 0) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "调整数量必须大于 0");
            }
            if (!seen.add(reqItem.getMaterialId())) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "同一物料在一张调整单里只能出现一次");
            }
            MdMaterial material = materialMapper.selectById(reqItem.getMaterialId());
            if (material == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "物料不存在：" + reqItem.getMaterialId());
            }

            BigDecimal price = reqItem.getPrice();
            if (PROFIT.equals(type)) {
                // 盘盈必须说得清按多少钱入账；不给价就退回物料参考进价
                if (price == null) {
                    price = material.getPurchasePrice();
                }
                if (price == null) {
                    throw BizException.of(ErrorCode.PARAM_ERROR,
                            "盘盈物料 " + material.getCode() + " 缺少入账单价，且物料未维护参考进价");
                }
                if (price.signum() < 0) {
                    throw BizException.of(ErrorCode.PARAM_ERROR, "入账单价不能为负");
                }
            } else {
                price = null; // 盘亏单价在过账时按实际均价回填
            }

            InvAdjustmentItem item = new InvAdjustmentItem();
            item.setAdjustmentId(adj.getId());
            item.setMaterialId(material.getId());
            item.setMaterialCode(material.getCode());
            item.setMaterialName(material.getName());
            item.setUnitName(material.getUnitName());
            item.setQty(reqItem.getQty());
            item.setPrice(price);
            item.setBatchNo(reqItem.getBatchNo());
            item.setAmount(price == null ? BigDecimal.ZERO
                    : reqItem.getQty().multiply(price).setScale(2, RoundingMode.HALF_UP));
            item.setRemark(reqItem.getRemark());
            itemMapper.insert(item);
        }
        return adj.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void confirm(Long id) {
        InvAdjustment adj = mustGet(id);
        if (!"DRAFT".equals(adj.getStatus())) {
            throw BizException.of(ErrorCode.INV_ADJUSTMENT_STATUS_INVALID,
                    "调整单当前状态为 " + adj.getStatus() + "，只有草稿可以确认过账");
        }
        // CAS 抢占：并发双击不能让同一张单过两次账
        int cas = adjustmentMapper.update(null, new LambdaUpdateWrapper<InvAdjustment>()
                .eq(InvAdjustment::getId, id)
                .eq(InvAdjustment::getStatus, "DRAFT")
                .set(InvAdjustment::getStatus, "CONFIRMED"));
        if (cas == 0) {
            throw BizException.of(ErrorCode.INV_ADJUSTMENT_STATUS_INVALID, "该调整单已处理，请刷新后重试");
        }

        boolean profit = PROFIT.equals(adj.getAdjustType());
        List<InvAdjustmentItem> items = itemsOf(id);
        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (InvAdjustmentItem item : items) {
            if (profit && (item.getPrice() == null || item.getPrice().signum() <= 0)) {
                throw BizException.of(ErrorCode.PARAM_ERROR,
                        "盘盈物料 " + item.getMaterialCode() + " 缺少入账单价，请补录后再确认");
            }
            StockChangeResult result = inventoryService.changeStock(StockChangeCommand.builder()
                    .bizType(profit ? BizType.STOCK_ADJUST_IN : BizType.STOCK_ADJUST_OUT)
                    .docNo(adj.getDocNo())
                    .warehouseId(adj.getWarehouseId())
                    .materialId(item.getMaterialId())
                    .qty(item.getQty())
                    .batchNo(item.getBatchNo())
                    .unitCost(profit ? item.getPrice() : null)
                    .refType("INV_ADJUSTMENT")
                    .refId(adj.getId())
                    .remark(adj.getReason())
                    .build());
            // 回填实际成本：盘亏的单价就是这一刻的移动加权均价
            item.setPrice(result.getUnitCost());
            item.setAmount(result.getAmount());
            itemMapper.updateById(item);
            totalQty = totalQty.add(item.getQty());
            totalAmount = totalAmount.add(result.getAmount());
        }

        // 只回写汇总字段：这里若用 updateById(adj)，会把 CAS 之前读到的 DRAFT 状态一起写回去，
        // 单据明明过了账却还是草稿，重复确认也就拦不住了
        adjustmentMapper.update(null, new LambdaUpdateWrapper<InvAdjustment>()
                .eq(InvAdjustment::getId, id)
                .set(InvAdjustment::getTotalQty, totalQty)
                .set(InvAdjustment::getTotalAmount, totalAmount));
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        InvAdjustment adj = mustGet(id);
        if (!"DRAFT".equals(adj.getStatus())) {
            throw BizException.of(ErrorCode.INV_ADJUSTMENT_STATUS_INVALID, "只有草稿可以作废");
        }
        adj.setStatus("CANCELLED");
        adjustmentMapper.updateById(adj);
    }

    /**
     * 红冲已过账的调整单：反向动一次库存。
     *
     * <p>盘盈红冲按当前均价出库（这批货早已混进库存统一计价，不能按原入账价抽走）；
     * 盘亏红冲按原结转成本入账，否则退货性质的修正在成本上会凭空产生损益。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void reverse(Long id, String reason) {
        InvAdjustment adj = mustGet(id);
        if ("REVERSED".equals(adj.getStatus())) {
            throw BizException.of(ErrorCode.DOC_ALREADY_REVERSED, "该调整单已红冲，不能重复操作");
        }
        if (!"CONFIRMED".equals(adj.getStatus())) {
            throw BizException.of(ErrorCode.INV_ADJUSTMENT_STATUS_INVALID, "只有已过账的调整单可以红冲");
        }
        int cas = adjustmentMapper.update(null, new LambdaUpdateWrapper<InvAdjustment>()
                .eq(InvAdjustment::getId, id)
                .eq(InvAdjustment::getStatus, "CONFIRMED")
                .set(InvAdjustment::getStatus, "REVERSED")
                .set(InvAdjustment::getReversedAt, LocalDateTime.now())
                .set(InvAdjustment::getReverseReason, reason));
        if (cas == 0) {
            throw BizException.of(ErrorCode.DOC_ALREADY_REVERSED, "该调整单已红冲，不能重复操作");
        }

        boolean profit = PROFIT.equals(adj.getAdjustType());
        for (InvAdjustmentItem item : itemsOf(id)) {
            inventoryService.changeStock(StockChangeCommand.builder()
                    .bizType(profit ? BizType.STOCK_ADJUST_IN_REVERSE : BizType.STOCK_ADJUST_OUT_REVERSE)
                    .docNo(adj.getDocNo())
                    .warehouseId(adj.getWarehouseId())
                    .materialId(item.getMaterialId())
                    .qty(item.getQty())
                    .batchNo(item.getBatchNo())
                    .unitCost(profit ? null : item.getPrice())
                    .refType("INV_ADJUSTMENT_REVERSE")
                    .refId(adj.getId())
                    .remark("红冲：" + (reason == null ? "" : reason))
                    .build());
        }
    }

    public AdjustmentDetail detail(Long id) {
        InvAdjustment adj = mustGet(id);
        return new AdjustmentDetail(adj, itemsOf(id));
    }

    public PageResult<InvAdjustment> page(AdjustmentQuery query) {
        QueryWrapper<InvAdjustment> wrapper = new QueryWrapper<>();
        if (StringUtils.hasText(query.getAdjustType())) {
            wrapper.eq("adjust_type", query.getAdjustType());
        }
        if (StringUtils.hasText(query.getStatus())) {
            wrapper.eq("status", query.getStatus());
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("doc_no", kw).or().like("reason", kw).or().like("warehouse_name", kw));
        }
        wrapper.orderByDesc("adjust_date").orderByDesc("created_at");
        return PageResult.of(adjustmentMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    private InvAdjustment mustGet(Long id) {
        InvAdjustment adj = adjustmentMapper.selectById(id);
        if (adj == null) {
            throw BizException.of(ErrorCode.DOC_NOT_FOUND, "调整单不存在");
        }
        return adj;
    }

    private List<InvAdjustmentItem> itemsOf(Long id) {
        return itemMapper.selectList(new QueryWrapper<InvAdjustmentItem>().eq("adjustment_id", id));
    }

    public record AdjustmentDetail(InvAdjustment adjustment, List<InvAdjustmentItem> items) {
    }

    @lombok.Data
    @lombok.EqualsAndHashCode(callSuper = true)
    public static class AdjustmentQuery extends PageQuery {
        private String adjustType;
        private String status;
    }
}