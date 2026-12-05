package com.liteerp.sales.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 销售退货单：客户把货退回来。
 *
 * <p>成本按原出库成本回补，不按当前均价——退货是撤销那一次出库，
 * 若按均价回补，一次退货就会把历史毛利算错。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sal_return")
@Schema(description = "销售退货单")
public class SalReturn extends BaseEntity {

    private String docNo;

    private Long shipmentId;
    private String shipmentNo;

    private Long customerId;
    private String customerName;

    private Long warehouseId;
    private String warehouseName;

    private LocalDate returnDate;

    @Schema(description = "DRAFT / CONFIRMED / REVERSED / CANCELLED")
    private String status;

    private BigDecimal totalAmount;
    private BigDecimal costAmount;
    private BigDecimal amountExTax;
    private BigDecimal taxAmount;

    private String remark;
    private LocalDateTime confirmedAt;
    private LocalDateTime reversedAt;
    private String reverseReason;
}