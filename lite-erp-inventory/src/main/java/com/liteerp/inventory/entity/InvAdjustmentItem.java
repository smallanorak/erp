package com.liteerp.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_adjustment_item")
@Schema(description = "库存调整单明细")
public class InvAdjustmentItem extends BaseEntity {

    private Long adjustmentId;
    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unitName;

    @Schema(description = "调整数量（正数，方向由表头 adjustType 决定）")
    private BigDecimal qty;

    @Schema(description = "单位成本：盘盈为入账成本，盘亏为过账时结转的实际均价")
    private BigDecimal price;

    @Schema(description = "批次号：启用批次管理的物料必须指定，盘盈即为该批的入账批号")
    private String batchNo;

    private BigDecimal amount;
    private String remark;
}