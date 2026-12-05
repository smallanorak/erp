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

    private BigDecimal qty;
    private BigDecimal price;
    private BigDecimal amount;
}