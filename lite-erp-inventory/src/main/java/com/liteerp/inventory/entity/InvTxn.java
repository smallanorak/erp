package com.liteerp.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 出入库流水：只追加不修改，是库存账的原始凭证。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_txn")
@Schema(description = "库存流水")
public class InvTxn extends BaseEntity {

    private String docNo;

    @Schema(description = "业务类型，见 BizType")
    private String bizType;

    @Schema(description = "1 入库 / -1 出库")
    private Integer direction;

    private Long warehouseId;
    private String warehouseName;

    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unitName;

    @Schema(description = "变动数量（正数）")
    private BigDecimal qty;

    @Schema(description = "变动前数量")
    private BigDecimal beforeQty;

    @Schema(description = "变动后数量")
    private BigDecimal afterQty;

    @Schema(description = "单位成本")
    private BigDecimal unitCost;

    @Schema(description = "变动金额")
    private BigDecimal amount;

    @Schema(description = "来源单据类型")
    private String refType;

    @Schema(description = "来源单据 ID")
    private Long refId;

    @Schema(description = "批次号（物料启用批次管理时必填）")
    private String batchNo;

    /** 生产日期与到期日：只对启用效期管理的物料填写，用于临期预警 */
    private java.time.LocalDate productionDate;
    private java.time.LocalDate expiryDate;

    private String remark;
}