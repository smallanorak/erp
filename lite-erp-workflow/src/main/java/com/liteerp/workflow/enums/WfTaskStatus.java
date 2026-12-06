package com.liteerp.workflow.enums;

/**
 * 审批任务状态。
 */
public enum WfTaskStatus {
    PENDING("待审批"),
    APPROVED("已通过"),
    REJECTED("已驳回"),
    /** 同节点已有人通过（ANY 模式），或整单被驳回/撤回，剩下的待办自动作废 */
    CANCELLED("已失效"),
    /** 节点解析不出审批人，引擎整节点跳过；留一条记录，避免"无审批直接过账"没有任何痕迹 */
    SKIPPED("无人可批已跳过");

    private final String label;

    WfTaskStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}