package com.liteerp.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 库存余额（仓库 + 物料 维度）。
 * 由 {@code InventoryService} 独占写入，任何业务模块不得直接 update 本表。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_stock")
@Schema(description = "库存余额")
public class InvStock extends BaseEntity {

    private Long warehouseId;
    private String warehouseName;

    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unitName;

    @Schema(description = "现存量")
    private BigDecimal qty;

    @Schema(description = "锁定量（已出单未发货）")
    private BigDecimal lockedQty;

    @Schema(description = "移动加权平均成本")
    private BigDecimal avgCost;

    private LocalDateTime lastTxnAt;
}