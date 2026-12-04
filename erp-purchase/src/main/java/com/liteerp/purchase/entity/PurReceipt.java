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

    @Schema(description = "DRAFT / CONFIRMED / CANCELLED")
    private String status;

    private BigDecimal totalAmount;
    private String remark;
    private LocalDateTime confirmedAt;
}