package com.liteerp.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 收付款核销明细：一张收付款单可以核销多笔应收应付。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_settlement_item")
public class FinSettlementItem extends BaseEntity {

    private Long settlementId;
    private Long arApId;
    private BigDecimal amount;
}