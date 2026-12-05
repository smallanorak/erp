package com.liteerp.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_settlement")
@Schema(description = "收付款单")
public class FinSettlement extends BaseEntity {

    private String docNo;

    @Schema(description = "RECEIPT 收款 / PAYMENT 付款")
    private String type;

    private String partnerType;
    private Long partnerId;
    private String partnerName;

    @Schema(description = "本次收付金额")
    private BigDecimal amount;

    @Schema(description = "CASH 现金 / BANK 银行转账 / OTHER 其他")
    private String method;

    private LocalDate settleDate;

    @Schema(description = "CONFIRMED 已核销 / REVERSED 已反核销")
    private String status;

    private String remark;

    @Schema(description = "反核销时间，null 表示未反核销")
    private LocalDateTime reversedAt;

    @Schema(description = "反核销原因")
    private String reverseReason;
}