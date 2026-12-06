package com.liteerp.workflow.enums;

/**
 * 审批实例状态。
 *
 * <pre>
 * RUNNING --全部节点通过--> APPROVED   单据过账
 *    |----任一节点驳回-----> REJECTED   单据退回草稿，改完可再提
 *    |----申请人撤回-------> WITHDRAWN  单据退回草稿
 * </pre>
 */
public enum WfStatus {
    RUNNING("审批中"),
    APPROVED("已通过"),
    REJECTED("已驳回"),
    WITHDRAWN("已撤回");

    private final String label;

    WfStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}