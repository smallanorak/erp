package com.liteerp.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.enums.BizType;
import com.liteerp.common.enums.DocStatus;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.common.util.DocNoGenerator;
import com.liteerp.inventory.dto.StockChangeCommand;
import com.liteerp.inventory.dto.StockChangeResult;
import com.liteerp.inventory.entity.InvTransfer;
import com.liteerp.inventory.entity.InvTransferItem;
import com.liteerp.inventory.mapper.InvTransferItemMapper;
import com.liteerp.inventory.mapper.InvTransferMapper;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.mapper.MdMaterialMapper;
import com.liteerp.masterdata.mapper.MdWarehouseMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 仓库调拨服务。
 *
 * <p>调拨最容易犯的错是"总金额漂移"：出库按源仓均价计价，入库却按目标仓自己的均价重算，
 * 结果两个仓加起来的库存金额跟调拨前对不上，差额无处可去。</p>
 *
 * <p>这里的做法是：<b>出库拿到多少钱，就用多少钱倒推单价入库</b>。入库单价 = 出库金额 / 数量，
 * 于是源仓减掉的金额与目标仓加上的金额严格相等，总账守恒。代价是入库单价可能出现四位小数，
 * 这是移动加权平均固有的精度行为，不是误差累积。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferService {

    private final InvTransferMapper transferMapper;
    private final InvTransferItemMapper transferItemMapper;
    private final MdWarehouseMapper warehouseMapper;
    private final MdMaterialMapper materialMapper;
    private final InventoryService inventoryService;
    private final DocNoGenerator docNoGenerator;
    private final com.liteerp.common.plugin.PluginRegistry pluginRegistry;

    public PageResult<InvTransfer> page(PageQuery query, String status) {
        QueryWrapper<InvTransfer> wrapper = new QueryWrapper<>();
        if (StringUtils.hasText(status)) {
            wrapper.eq("status", status);
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("doc_no", kw)
                    .or().like("from_warehouse_name", kw)
                    .or().like("to_warehouse_name", kw));
        }
        wrapper.orderByDesc("transfer_date").orderByDesc("created_at");
        return PageResult.of(transferMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    public TransferDetail detail(Long id) {
        InvTransfer entity = transferMapper.selectById(id);
        if (entity == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "调拨单不存在");
        }
        List<InvTransferItem> items = transferItemMapper.selectList(
                new QueryWrapper<InvTransferItem>().eq("transfer_id", id).orderByAsc("id"));
        return new TransferDetail(entity, items);
    }

    @Transactional(rollbackFor = Exception.class)
    public Long save(TransferRequest request) {
        if (request.getFromWarehouseId() == null || request.getToWarehouseId() == null) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "请选择调出与调入仓库");
        }
        if (request.getFromWarehouseId().equals(request.getToWarehouseId())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "调出仓库与调入仓库不能相同");
        }
        MdWarehouse from = warehouseMapper.selectById(request.getFromWarehouseId());
        MdWarehouse to = warehouseMapper.selectById(request.getToWarehouseId());
        if (from == null || to == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "仓库不存在");
        }
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "请至少添加一行调拨明细");
        }

        InvTransfer entity;
        boolean isNew = request.getId() == null;
        if (isNew) {
            entity = new InvTransfer();
            entity.setDocNo(docNoGenerator.next("DB", null));
            entity.setStatus(DocStatus.DRAFT.name());
        } else {
            entity = transferMapper.selectById(request.getId());
            if (entity == null || !DocStatus.DRAFT.name().equals(entity.getStatus())) {
                throw BizException.of(ErrorCode.INV_TRANSFER_INVALID, "调拨单当前状态不允许修改");
            }
            transferItemMapper.delete(new QueryWrapper<InvTransferItem>().eq("transfer_id", entity.getId()));
        }

        entity.setFromWarehouseId(from.getId());
        entity.setFromWarehouseName(from.getName());
        entity.setToWarehouseId(to.getId());
        entity.setToWarehouseName(to.getName());
        entity.setTransferDate(request.getTransferDate() == null ? LocalDate.now() : request.getTransferDate());
        entity.setRemark(request.getRemark());

        List<InvTransferItem> items = new ArrayList<>();
        for (TransferRequest.Item row : request.getItems()) {
            if (row.getQty() == null || row.getQty().signum() <= 0) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "调拨数量必须大于 0");
            }
            MdMaterial material = materialMapper.selectById(row.getMaterialId());
            if (material == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "物料不存在");
            }
            InvTransferItem item = new InvTransferItem();
            item.setTransferId(entity.getId());
            item.setMaterialId(material.getId());
            item.setMaterialCode(material.getCode());
            item.setMaterialName(material.getName());
            item.setUnitName(material.getUnitName());
            item.setBatchNo(row.getBatchNo());
            item.setQty(row.getQty());
            items.add(item);
        }

        if (isNew) {
            transferMapper.insert(entity);
        } else {
            transferMapper.updateById(entity);
        }
        for (InvTransferItem item : items) {
            item.setTransferId(entity.getId());
            transferItemMapper.insert(item);
        }
        return entity.getId();
    }

    /**
     * 确认调拨：源仓出 → 目标仓入，成本金额原样搬过去。
     */
    @Transactional(rollbackFor = Exception.class)
    public void confirm(Long id) {
        InvTransfer entity = transferMapper.selectById(id);
        if (entity == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "调拨单不存在");
        }
        if (!DocStatus.DRAFT.name().equals(entity.getStatus())) {
            throw BizException.of(ErrorCode.INV_TRANSFER_INVALID, "只有草稿状态可确认调拨");
        }
        List<InvTransferItem> items = transferItemMapper.selectList(
                new QueryWrapper<InvTransferItem>().eq("transfer_id", id));
        if (items.isEmpty()) {
            throw BizException.of(ErrorCode.INV_TRANSFER_INVALID, "调拨单没有明细");
        }

        BigDecimal total = BigDecimal.ZERO;
        for (InvTransferItem item : items) {
            StockChangeResult out = inventoryService.changeStock(StockChangeCommand.builder()
                    .bizType(BizType.STOCK_TRANSFER_OUT)
                    .docNo(entity.getDocNo())
                    .warehouseId(entity.getFromWarehouseId())
                    .materialId(item.getMaterialId())
                    .qty(item.getQty())
                    .batchNo(item.getBatchNo())
                    .refType("INV_TRANSFER")
                    .refId(entity.getId())
                    .remark("调拨至 " + entity.getToWarehouseName())
                    .build());

            BigDecimal amount = out.getAmount() == null ? BigDecimal.ZERO : out.getAmount();
            BigDecimal unitCost = amount.divide(item.getQty(), 4, RoundingMode.HALF_UP);

            inventoryService.changeStock(StockChangeCommand.builder()
                    .bizType(BizType.STOCK_TRANSFER_IN)
                    .docNo(entity.getDocNo())
                    .warehouseId(entity.getToWarehouseId())
                    .materialId(item.getMaterialId())
                    .qty(item.getQty())
                    .unitCost(unitCost)
                    .batchNo(item.getBatchNo())
                    .refType("INV_TRANSFER")
                    .refId(entity.getId())
                    .remark("调拨自 " + entity.getFromWarehouseName())
                    .build());

            item.setUnitCost(unitCost);
            item.setAmount(amount);
            transferItemMapper.updateById(item);
            total = total.add(amount);
        }

        entity.setTotalAmount(total);
        entity.setStatus(DocStatus.CONFIRMED.name());
        entity.setConfirmedAt(LocalDateTime.now());
        transferMapper.updateById(entity);
        pluginRegistry.publishConfirmed(com.liteerp.common.plugin.DocumentEvent.of(
                "STOCK_TRANSFER", entity.getDocNo(), entity.getId(), null, total));
        log.info("调拨完成 docNo={} {} -> {} 金额={}", entity.getDocNo(),
                entity.getFromWarehouseName(), entity.getToWarehouseName(), total);
    }

    /**
     * 红冲调拨：货从目标仓搬回源仓，按确认时的单价原路返回。
     */
    @Transactional(rollbackFor = Exception.class)
    public void reverse(Long id, String reason) {
        InvTransfer entity = transferMapper.selectById(id);
        if (entity == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "调拨单不存在");
        }
        if (DocStatus.REVERSED.name().equals(entity.getStatus())) {
            throw BizException.of(ErrorCode.DOC_ALREADY_REVERSED, "该调拨单已红冲，不能重复操作");
        }
        if (!DocStatus.CONFIRMED.name().equals(entity.getStatus())) {
            throw BizException.of(ErrorCode.DOC_STATUS_NOT_REVERSIBLE,
                    "只有已确认的调拨单可以红冲，当前状态：" + entity.getStatus());
        }

        List<InvTransferItem> items = transferItemMapper.selectList(
                new QueryWrapper<InvTransferItem>().eq("transfer_id", id));
        for (InvTransferItem item : items) {
            inventoryService.changeStock(StockChangeCommand.builder()
                    .bizType(BizType.STOCK_TRANSFER_IN_REVERSE)
                    .docNo(entity.getDocNo())
                    .warehouseId(entity.getToWarehouseId())
                    .materialId(item.getMaterialId())
                    .qty(item.getQty())
                    .batchNo(item.getBatchNo())
                    .refType("INV_TRANSFER")
                    .refId(entity.getId())
                    .remark("红冲调拨：" + (reason == null ? "未填写原因" : reason))
                    .build());

            inventoryService.changeStock(StockChangeCommand.builder()
                    .bizType(BizType.STOCK_TRANSFER_OUT_REVERSE)
                    .docNo(entity.getDocNo())
                    .warehouseId(entity.getFromWarehouseId())
                    .materialId(item.getMaterialId())
                    .qty(item.getQty())
                    .unitCost(item.getUnitCost())
                    .batchNo(item.getBatchNo())
                    .refType("INV_TRANSFER")
                    .refId(entity.getId())
                    .remark("红冲调拨：" + (reason == null ? "未填写原因" : reason))
                    .build());
        }

        entity.setStatus(DocStatus.REVERSED.name());
        entity.setReversedAt(LocalDateTime.now());
        entity.setReverseReason(reason);
        transferMapper.updateById(entity);
        log.info("调拨红冲完成 docNo={}", entity.getDocNo());
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        InvTransfer entity = transferMapper.selectById(id);
        if (entity == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "调拨单不存在");
        }
        if (!DocStatus.DRAFT.name().equals(entity.getStatus())) {
            throw BizException.of(ErrorCode.INV_TRANSFER_INVALID, "只有草稿可以作废");
        }
        entity.setStatus(DocStatus.CANCELLED.name());
        transferMapper.updateById(entity);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        InvTransfer entity = transferMapper.selectById(id);
        if (entity == null) {
            return;
        }
        if (!DocStatus.DRAFT.name().equals(entity.getStatus())) {
            throw BizException.of(ErrorCode.INV_TRANSFER_INVALID, "只有草稿可以删除");
        }
        transferItemMapper.delete(new QueryWrapper<InvTransferItem>().eq("transfer_id", id));
        transferMapper.deleteById(id);
    }

    @Data
    public static class TransferRequest {
        private Long id;
        private Long fromWarehouseId;
        private Long toWarehouseId;
        private LocalDate transferDate;
        private String remark;
        private List<Item> items;

        @Data
        public static class Item {
            private Long materialId;
            private BigDecimal qty;
            private String batchNo;
        }
    }

    public record TransferDetail(InvTransfer header, List<InvTransferItem> items) {
    }
}