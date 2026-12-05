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
    /** 库存主单位名称 */
    private String unitName;

    /** 录入单位名称：副单位录入时用来显示"2 吨"，qty/price 已折算成主单位 */
    private String inputUnit;
    /** 录入数量（按 inputUnit 计） */
    private BigDecimal inputQty;
    /** 1 录入单位 = inputRate 主单位 */
    private BigDecimal inputRate;

    /** 主单位数量 */
    private BigDecimal qty;
    /** 已入库数量，用于控制超收 */
    private BigDecimal receivedQty;
    private BigDecimal price;
    private BigDecimal amount;
    private String remark;
}