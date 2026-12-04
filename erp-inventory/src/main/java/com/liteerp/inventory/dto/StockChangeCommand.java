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
}