package com.liteerp.sales.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sal_order_item")
public class SalOrderItem extends BaseEntity {

    private Long orderId;

    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unitName;

    private BigDecimal qty;
    /** 已出库数量 */
    private BigDecimal shippedQty;
    private BigDecimal price;
    private BigDecimal amount;
    private String remark;
}