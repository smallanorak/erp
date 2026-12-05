package com.liteerp.purchase.entity;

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
@TableName("pur_receipt")
@Schema(description = "采购入库单")
public class PurReceipt extends BaseEntity {

    private String docNo;

    private Long orderId;
    private String orderNo;

    private Long supplierId;
    private String supplierName;

    private Long warehouseId;
    private String warehouseName;

    private LocalDate receiptDate;

    @Schema(description = "DRAFT / CONFIRMED / REVERSED / CANCELLED")
    private String status;

    private BigDecimal totalAmount;

    /** 价税分离：不含税金额与税额（totalAmount 为价税合计） */
    private BigDecimal amountExTax;
    private BigDecimal taxAmount;

    private String remark;
    private LocalDateTime confirmedAt;

    @Schema(description = "红冲时间，非空表示已红冲")
    private LocalDateTime reversedAt;

    @Schema(description = "红冲原因，便于事后追溯是谁、为什么冲的")
    private String reverseReason;
}