package com.liteerp.inventory.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 库存变动结果：告知调用方本次实际成本，供后续成本结转与账务挂账使用。
 */
@Data
@AllArgsConstructor
public class StockChangeResult {

    private Long stockId;
    private BigDecimal unitCost;
    private BigDecimal amount;
    private BigDecimal afterQty;
}