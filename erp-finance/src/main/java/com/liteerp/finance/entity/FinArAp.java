package com.liteerp.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 应收 / 应付台账。
 * 每一笔往来都挂在具体来源单据上（采购入库、销售出库），保证账能倒查回业务。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_ar_ap")
@Schema(description = "应收应付")
public class FinArAp extends BaseEntity {

    private String docNo;

    @Schema(description = "AR 应收 / AP 应付")
    private String type;

    @Schema(description = "CUSTOMER / SUPPLIER")
    private String partnerType;

    private Long partnerId;
    private String partnerName;

    @Schema(description = "来源单据类型")
    private String sourceType;

    private Long sourceId;
    private String sourceNo;

    @Schema(description = "应收/应付金额")
    private BigDecimal amount;

    @Schema(description = "已核销金额")
    private BigDecimal settledAmount;

    @Schema(description = "未结余额")
    private BigDecimal balance;

    @Schema(description = "OPEN / PARTIAL / SETTLED")
    private String status;

    @Schema(description = "业务日期")
    private LocalDate bizDate;

    @Schema(description = "到期日")
    private LocalDate dueDate;

    /** 价税分离：不含税金额与税额（amount 为价税合计） */
    private BigDecimal amountExTax;
    private BigDecimal taxAmount;

    private String remark;
}