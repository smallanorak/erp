package com.liteerp.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 发票台账。
 *
 * <p>2026 年金税四期下"四流合一"是硬校验：订单流、货物流、资金流、发票流要能互相印证。
 * 这个表不是开票工具（中小企业多数仍在电子税局网页开票），而是把已开的票登记进来，
 * 与入库/出库单据勾稽，回答"这票对应哪批货、钱收没收"。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_invoice")
@Schema(description = "发票台账")
public class FinInvoice extends BaseEntity {

    @Schema(description = "IN 进项 / OUT 销项")
    private String direction;

    @Schema(description = "SPECIAL 专票 / NORMAL 普票 / DIGITAL 数电票")
    private String invoiceType;

    private String invoiceNo;
    private String invoiceCode;

    @Schema(description = "CUSTOMER / SUPPLIER")
    private String partnerType;
    private Long partnerId;
    private String partnerName;

    private LocalDate invoiceDate;

    private BigDecimal amountExTax;
    private BigDecimal taxRate;
    private BigDecimal taxAmount;
    private BigDecimal totalAmount;

    /** 已勾稽金额（= 所有勾稽明细之和） */
    private BigDecimal matchedAmount;

    @Schema(description = "UNMATCHED / PARTIAL / MATCHED")
    private String status;

    private String remark;
}