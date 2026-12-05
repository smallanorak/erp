package com.liteerp.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("pur_receipt_item")
public class PurReceiptItem extends BaseEntity {

    private Long receiptId;
    private Long orderItemId;

    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unitName;

    /** 批次号：物料启用批次管理时由录入人指定 */
    private String batchNo;

    /** 生产日期：可选。留空时按物料的保质期天数从入库当天推算 */
    private java.time.LocalDate productionDate;

    /** 到期日：可选。留空时由生产日期 + 保质期天数推算 */
    private java.time.LocalDate expiryDate;

    private BigDecimal qty;
    private BigDecimal price;
    private BigDecimal amount;

    /** 已退货数量：累计值，退货确认时回写，保证"已退 + 待退 <= 入库" */
    private BigDecimal returnedQty;
}