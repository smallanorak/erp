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
@TableName("pur_order")
@Schema(description = "采购订单")
public class PurOrder extends BaseEntity {

    private String docNo;

    private Long supplierId;
    private String supplierName;

    private LocalDate orderDate;
    private LocalDate expectDate;

    private Long warehouseId;
    private String warehouseName;

    @Schema(description = "DRAFT / CONFIRMED / CLOSED / CANCELLED")
    private String status;

    private BigDecimal totalAmount;
    private String remark;
    private LocalDateTime confirmedAt;
}