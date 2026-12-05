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

    /** 录入单位名称：副单位录入时用来显示"2 吨"，qty/price 已折算成主单位 */
    private String inputUnit;
    /** 录入数量（按 inputUnit 计） */
    private BigDecimal inputQty;
    /** 1 录入单位 = inputRate 主单位 */
    private BigDecimal inputRate;

    private BigDecimal qty;
    /** 已出库数量 */
    private BigDecimal shippedQty;
    private BigDecimal price;
    private BigDecimal amount;
    private String remark;
}