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

    /** 录入单位名称：副单位录入时用来显示"2 吨"，qty/price 已折算成主单位 */
    private String inputUnit;
    /** 录入数量（按 inputUnit 计） */
    private BigDecimal inputQty;
    /** 1 录入单位 = inputRate 主单位 */
    private BigDecimal inputRate;

    /** 批次号：物料启用批次管理时，出库必须指明从哪一批扣 */
    private String batchNo;

    private BigDecimal qty;
    private BigDecimal price;
    private BigDecimal amount;
    private BigDecimal costAmount;

    /** 已退货数量：累计值，退货确认时回写 */
    private BigDecimal returnedQty;
}