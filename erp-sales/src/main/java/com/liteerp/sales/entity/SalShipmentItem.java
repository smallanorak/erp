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

    /** 批次号：物料启用批次管理时，出库必须指明从哪一批扣 */
    private String batchNo;

    private BigDecimal qty;
    private BigDecimal price;
    private BigDecimal amount;
    private BigDecimal costAmount;

    /** 已退货数量：累计值，退货确认时回写 */
    private BigDecimal returnedQty;
}