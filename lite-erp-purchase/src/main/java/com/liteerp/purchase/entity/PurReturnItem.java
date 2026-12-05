package com.liteerp.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("pur_return_item")
public class PurReturnItem extends BaseEntity {

    private Long returnId;
    private Long receiptItemId;

    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unitName;

    private String batchNo;

    private BigDecimal qty;
    private BigDecimal price;
    private BigDecimal amount;
    private BigDecimal taxRate;
}