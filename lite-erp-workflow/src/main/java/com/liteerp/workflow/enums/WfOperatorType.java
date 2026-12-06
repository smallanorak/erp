package com.liteerp.workflow.enums;

/**
 * 节点操作人类型。
 *
 * <p>只保留三种，是因为再多的"动态审批人"配置在中小团队里都没人维护：
 * 按角色（岗位）、按人、按组织（申请人部门负责人），足够覆盖实际场景。</p>
 */
public enum WfOperatorType {
    /** 指定角色下的所有启用用户 */
    ROLE,
    /** 指定用户 */
    USER,
    /** 申请人所在部门的负责人 */
    DEPT_MANAGER
}