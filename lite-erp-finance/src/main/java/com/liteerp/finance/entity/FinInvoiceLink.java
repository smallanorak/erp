package com.liteerp.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 票—单勾稽明细：一张发票可以对应多张入库/出库单，一张单据也可能被多张票分摊。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_invoice_link")
public class FinInvoiceLink extends BaseEntity {

    private Long invoiceId;

    /** 来源单据类型：PUR_RECEIPT / SAL_SHIPMENT / PUR_RETURN / SAL_RETURN */
    private String sourceType;
    private Long sourceId;
    private String sourceNo;

    private BigDecimal amount;
}