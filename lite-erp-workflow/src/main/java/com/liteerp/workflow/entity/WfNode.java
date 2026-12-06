package com.liteerp.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 流程节点。seq_no 从 1 开始，按顺序执行。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wf_node")
@Schema(description = "审批流程节点")
public class WfNode extends BaseEntity {

    private Long defId;
    private Integer seqNo;
    private String name;

    @Schema(description = "ROLE / USER / DEPT_MANAGER")
    private String operatorType;

    @Schema(description = "ROLE 存角色码，USER 存用户 id，DEPT_MANAGER 留空")
    private String operatorValue;

    @Schema(description = "界面展示用的操作人描述")
    private String operatorLabel;

    @Schema(description = "ANY 任一人通过即可 / ALL 需全员通过")
    private String approveMode;
}