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
@TableName("sal_shipment")
@Schema(description = "销售出库单")
public class SalShipment extends BaseEntity {

    private String docNo;

    private Long orderId;
    private String orderNo;

    private Long customerId;
    private String customerName;

    private Long warehouseId;
    private String warehouseName;

    private LocalDate shipmentDate;

    @Schema(description = "DRAFT / CONFIRMED / CANCELLED")
    private String status;

    @Schema(description = "销售金额")
    private BigDecimal totalAmount;

    @Schema(description = "出库成本（移动加权平均结转）")
    private BigDecimal costAmount;

    private String remark;
    private LocalDateTime confirmedAt;
}