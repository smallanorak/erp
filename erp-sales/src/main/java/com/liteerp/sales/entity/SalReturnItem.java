package com.liteerp.sales.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sal_return_item")
public class SalReturnItem extends BaseEntity {

    private Long returnId;
    private Long shipmentItemId;

    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unitName;

    private String batchNo;

    private BigDecimal qty;
    private BigDecimal price;
    private BigDecimal amount;

    /** 原出库成本单价与金额，用于库存回补与毛利还原 */
    private BigDecimal costPrice;
    private BigDecimal costAmount;

    private BigDecimal taxRate;
}