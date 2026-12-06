package com.liteerp.workflow.core;

import java.util.List;

/**
 * 审批人解析扩展点。
 *
 * <p>审批域不直接读 sys_user / sys_role / sys_dept：这些是系统域的表，
 * 由系统域实现本接口，审批域只认"给定节点配置 + 申请人，返回一批审批人"。
 * 这样审批模块可以独立测试，也不会把组织模型焊死在里面。</p>
 */
public interface WfAssigneeResolver {

    List<WfAssignee> resolve(String operatorType, String operatorValue, Long applicantId);

    /** 节点操作人的展示文案，例如"部门经理（采购部）"、"角色：销售员"。系统域实现。 */
    default String label(String operatorType, String operatorValue) {
        return null;
    }

    /** 员工与部门在系统域，审批域只需要 id + 姓名 */
    record WfAssignee(Long userId, String name) {
    }
}