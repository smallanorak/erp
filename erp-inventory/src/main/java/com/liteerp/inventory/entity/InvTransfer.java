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
 * 仓库调拨单：同一物料在两个仓库之间移动。
 *
 * <p>调拨不改变企业总库存与总金额，只改变分布。因此出库按源仓均价计价，
 * 入库必须用"同一笔金额"倒推单价，否则目标仓按自己的均价重算会导致总金额漂移。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_transfer")
@Schema(description = "仓库调拨单")
public class InvTransfer extends BaseEntity {

    private String docNo;

    private Long fromWarehouseId;
    private String fromWarehouseName;

    private Long toWarehouseId;
    private String toWarehouseName;

    private LocalDate transferDate;

    @Schema(description = "DRAFT / CONFIRMED / REVERSED / CANCELLED")
    private String status;

    /** 调拨成本金额（出库成本 = 入库成本，保证守恒） */
    private BigDecimal totalAmount;

    private String remark;
    private LocalDateTime confirmedAt;
    private LocalDateTime reversedAt;
    private String reverseReason;
}