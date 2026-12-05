package com.liteerp.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 库存调整单（盘盈 / 盘亏）。
 *
 * <p>一张单只走一个方向：盘盈只增、盘亏只减。一次盘点同时有盈有亏时开两张单，
 * 这是刻意的——库存唯一写入口 {@code changeStock} 要求方向单一，
 * 让单据迁就写入口，比让写入口迁就单据安全得多。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_adjustment")
@Schema(description = "库存调整单")
public class InvAdjustment extends BaseEntity {

    private String docNo;

    @Schema(description = "PROFIT 盘盈 / LOSS 盘亏")
    private String adjustType;

    private Long warehouseId;
    private String warehouseName;
    private LocalDate adjustDate;

    @Schema(description = "调整原因，必填——说不清原因的调整就是账外账")
    private String reason;

    private BigDecimal totalQty;
    private BigDecimal totalAmount;

    @Schema(description = "DRAFT / CONFIRMED / REVERSED / CANCELLED")
    private String status;

    private LocalDateTime reversedAt;
    private String reverseReason;
    private String remark;
}