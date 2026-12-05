package com.liteerp.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 采购退货单：把入库的货退回供应商。
 *
 * <p>与"红冲入库单"的区别是颗粒度：红冲是整单否决（当作没发生），
 * 退货是部分行为——收了 100 件，坏了两件退回去，其余照收。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("pur_return")
@Schema(description = "采购退货单")
public class PurReturn extends BaseEntity {

    private String docNo;

    private Long receiptId;
    private String receiptNo;

    private Long supplierId;
    private String supplierName;

    private Long warehouseId;
    private String warehouseName;

    private LocalDate returnDate;

    @Schema(description = "DRAFT / CONFIRMED / REVERSED / CANCELLED")
    private String status;

    private BigDecimal totalAmount;
    private BigDecimal amountExTax;
    private BigDecimal taxAmount;

    private String remark;
    private LocalDateTime confirmedAt;
    private LocalDateTime reversedAt;
    private String reverseReason;
}