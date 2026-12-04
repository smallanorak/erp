package com.liteerp.sales.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sal_shipment_item")
public class SalShipmentItem extends BaseEntity {

    private Long shipmentId;
    private Long orderItemId;

    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unitName;

    private BigDecimal qty;
    private BigDecimal price;
    private BigDecimal amount;
    private BigDecimal costAmount;
}