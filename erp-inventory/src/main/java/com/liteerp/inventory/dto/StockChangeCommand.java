package com.liteerp.inventory.dto;

import com.liteerp.common.enums.BizType;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 库存变动指令。qty 一律传正数，方向由 BizType 决定。
 */
@Data
@Builder
public class StockChangeCommand {

    private BizType bizType;
    private String docNo;
    private Long warehouseId;
    private Long materialId;
    /** 变动数量（正数） */
    private BigDecimal qty;
    /** 入库单价；出库忽略，按当前平均成本结转 */
    private BigDecimal unitCost;
    private String refType;
    private Long refId;
    private String remark;

    /**
     * 批次号。物料启用批次管理时必填：
     * 入库决定这批货归到哪个批次，出库必须指明从哪个批次扣——
     * 不指明就没法追溯，那批次管理就成了一句空话。
     */
    private String batchNo;

    /** 生产日期；不填则按物料保质期从入库日推算 */
    private java.time.LocalDate productionDate;

    /** 到期日；不填则由生产日 + 物料保质期推算 */
    private java.time.LocalDate expiryDate;
}