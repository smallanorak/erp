package com.liteerp.sales.entity;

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
@TableName("sal_order")
@Schema(description = "销售订单")
public class SalOrder extends BaseEntity {

    private String docNo;

    private Long customerId;
    private String customerName;

    private LocalDate orderDate;
    private LocalDate deliveryDate;

    private Long warehouseId;
    private String warehouseName;

    @Schema(description = "DRAFT / CONFIRMED / CLOSED / CANCELLED")
    private String status;

    private BigDecimal totalAmount;
    private String remark;
    private LocalDateTime confirmedAt;
}