package com.liteerp.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_transfer_item")
public class InvTransferItem extends BaseEntity {

    private Long transferId;

    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unitName;

    private String batchNo;

    private BigDecimal qty;
    private BigDecimal unitCost;
    private BigDecimal amount;
}