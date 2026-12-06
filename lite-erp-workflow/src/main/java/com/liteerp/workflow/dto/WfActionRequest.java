package com.liteerp.workflow.dto;

import lombok.Data;

/**
 * 审批动作的备注（通过/驳回共用）。
 */
@Data
public class WfActionRequest {

    /** 审批意见；驳回时建议填写，前端会提示 */
    private String comment;

    /**
     * 驳回方式，仅驳回时有效：
     * PREV（默认）退回上一节点重审，INITIATOR 打回整单退回发起人。
     */
    private String mode;
}