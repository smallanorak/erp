package com.liteerp.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 审批流程定义：一个业务类型一条，靠 min_amount 决定"多大的单据才需要审批"。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wf_definition")
@Schema(description = "审批流程定义")
public class WfDefinition extends BaseEntity {

    private String code;
    private String name;

    @Schema(description = "业务类型：PUR_ORDER / SAL_ORDER")
    private String bizType;

    @Schema(description = "触发阈值，0 表示所有单据都走审批")
    private BigDecimal minAmount;

    @Schema(description = "1 启用 0 停用")
    private Integer enabled;

    private String remark;
}