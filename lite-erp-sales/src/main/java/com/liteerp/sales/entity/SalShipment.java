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

    @Schema(description = "DRAFT / CONFIRMED / REVERSED / CANCELLED")
    private String status;

    @Schema(description = "销售金额")
    private BigDecimal totalAmount;

    /** 价税分离：不含税金额与税额（totalAmount 为价税合计） */
    private BigDecimal amountExTax;
    private BigDecimal taxAmount;

    @Schema(description = "出库成本（移动加权平均结转）")
    private BigDecimal costAmount;

    private String remark;
    private LocalDateTime confirmedAt;

    @Schema(description = "红冲时间，非空表示已红冲")
    private LocalDateTime reversedAt;

    @Schema(description = "红冲原因，便于事后追溯是谁、为什么冲的")
    private String reverseReason;
}