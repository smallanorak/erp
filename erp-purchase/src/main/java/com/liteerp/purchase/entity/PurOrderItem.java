package com.liteerp.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("pur_order_item")
public class PurOrderItem extends BaseEntity {

    private Long orderId;

    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unitName;

    private BigDecimal qty;
    /** 已入库数量，用于控制超收 */
    private BigDecimal receivedQty;
    private BigDecimal price;
    private BigDecimal amount;
    private String remark;
}