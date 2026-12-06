package com.liteerp.workflow.enums;

/**
 * 已接入审批的业务单据类型。
 *
 * <p>只列出真正有 WfBizHandler 实现的类型：允许配置一条没有任何业务实现的流程，
 * 只会让人提交后卡在"已提交"却永远不会过账，这种坑不如从字典里去掉。
 * 新接入一种单据 = 加一个枚举值 + 一个 WfBizHandler 实现。</p>
 */
public enum WfBizType {
    PUR_ORDER("采购订单"),
    SAL_ORDER("销售订单");

    private final String label;

    WfBizType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static String labelOf(String code) {
        for (WfBizType type : values()) {
            if (type.name().equals(code)) {
                return type.label;
            }
        }
        return code;
    }
}