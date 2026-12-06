package com.liteerp.system.service;

import com.liteerp.common.context.TenantContext;
import com.liteerp.workflow.core.WfAssigneeResolver;
import com.liteerp.workflow.enums.WfOperatorType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 审批人解析：把"角色 / 指定人 / 部门经理"翻译成具体的账号。
 *
 * <p>用 JdbcTemplate 直接查，是因为这里要跨 sys_user / sys_user_role / sys_role /
 * sys_employee / sys_dept 五张表做联查，用 MyBatis-Plus 的链式 API 反而更绕。
 * 租户条件显式带上：JdbcTemplate 不走多租户拦截器。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrgWfAssigneeResolver implements WfAssigneeResolver {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public List<WfAssignee> resolve(String operatorType, String operatorValue, Long applicantId) {
        Long tenantId = currentTenant();
        if (WfOperatorType.ROLE.name().equals(operatorType)) {
            return jdbcTemplate.query("""
                            select distinct u.id, u.real_name, u.username
                            from sys_user u
                            join sys_user_role ur on ur.user_id = u.id and ur.deleted = 0
                            join sys_role r on r.id = ur.role_id and r.deleted = 0
                            where u.tenant_id = ? and u.deleted = 0 and u.status = 1 and r.code = ?
                            order by u.id
                            """,
                    (rs, i) -> new WfAssignee(rs.getLong(1), display(rs.getString(2), rs.getString(3))),
                    tenantId, operatorValue);
        }

        if (WfOperatorType.USER.name().equals(operatorType)) {
            if (!StringUtils.hasText(operatorValue)) {
                return List.of();
            }
            Long userId;
            try {
                userId = Long.parseLong(operatorValue.trim());
            } catch (NumberFormatException e) {
                log.warn("审批节点指定人配置非法：{}", operatorValue);
                return List.of();
            }
            return jdbcTemplate.query("""
                            select u.id, u.real_name, u.username
                            from sys_user u
                            where u.id = ? and u.tenant_id = ? and u.deleted = 0 and u.status = 1
                            """,
                    (rs, i) -> new WfAssignee(rs.getLong(1), display(rs.getString(2), rs.getString(3))),
                    userId, tenantId);
        }

        if (WfOperatorType.DEPT_MANAGER.name().equals(operatorType)) {
            if (applicantId == null) {
                return List.of();
            }
            // 申请人 → 员工档案 → 部门；负责人是他本人时沿部门树往上找，
            // 所以"部门主管自己提单"由上级部门主管审批，不会退化成管理员兜底。
            List<Long> deptIds = jdbcTemplate.query("""
                            select dept_id from sys_employee
                            where user_id = ? and tenant_id = ? and dept_id is not null and deleted = 0
                            """,
                    (rs, i) -> (Long) rs.getObject(1), applicantId, tenantId);
            Set<Long> leaderIds = new LinkedHashSet<>();
            for (Long deptId : deptIds) {
                Long leaderId = firstLeaderAbove(deptId, applicantId, tenantId);
                if (leaderId != null) {
                    leaderIds.add(leaderId);
                }
            }
            List<WfAssignee> result = new ArrayList<>();
            for (Long leaderId : leaderIds) {
                result.addAll(jdbcTemplate.query("""
                                select u.id, u.real_name, u.username
                                from sys_user u
                                where u.id = ? and u.tenant_id = ? and u.deleted = 0 and u.status = 1
                                """,
                        (rs, i) -> new WfAssignee(rs.getLong(1), display(rs.getString(2), rs.getString(3))),
                        leaderId, tenantId));
            }
            return result;
        }

        return List.of();
    }

    /**
     * 沿部门树往上找第一个"不是申请人自己"的负责人。
     *
     * <p>层级上限 10 层只是防脏数据成环，正常组织不会超过 4 层。</p>
     */
    private Long firstLeaderAbove(Long deptId, Long applicantId, Long tenantId) {
        Long current = deptId;
        for (int depth = 0; depth < 10 && current != null && current > 0; depth++) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "select leader_user_id, parent_id from sys_dept where id = ? and tenant_id = ? and deleted = 0",
                    current, tenantId);
            if (rows.isEmpty()) {
                return null;
            }
            Map<String, Object> row = rows.get(0);
            Long leader = toLong(row.get("leader_user_id"));
            Long parent = toLong(row.get("parent_id"));
            if (leader != null && !leader.equals(applicantId)) {
                return leader;
            }
            current = parent;
        }
        return null;
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof Number n ? n.longValue() : Long.parseLong(value.toString());
    }

    @Override
    public String label(String operatorType, String operatorValue) {
        if (WfOperatorType.DEPT_MANAGER.name().equals(operatorType)) {
            return "申请人所在部门负责人（负责人本人时上探上级部门）";
        }
        if (WfOperatorType.ROLE.name().equals(operatorType) && StringUtils.hasText(operatorValue)) {
            List<String> names = jdbcTemplate.query(
                    "select name from sys_role where tenant_id = ? and code = ? and deleted = 0",
                    (rs, i) -> rs.getString(1), currentTenant(), operatorValue);
            return names.isEmpty() ? "角色：" + operatorValue : "角色：" + names.get(0);
        }
        if (WfOperatorType.USER.name().equals(operatorType) && StringUtils.hasText(operatorValue)) {
            long userId;
            try {
                userId = Long.parseLong(operatorValue.trim());
            } catch (NumberFormatException e) {
                // 配置里的脏数据不该让整个流程详情接口 500，退化成原始值展示
                return "指定人：" + operatorValue;
            }
            List<String> names = jdbcTemplate.query(
                    "select coalesce(nullif(real_name, ''), username) from sys_user where id = ? and tenant_id = ? and deleted = 0",
                    (rs, i) -> rs.getString(1), userId, currentTenant());
            return names.isEmpty() ? "指定人" : "指定人：" + names.get(0);
        }
        return null;
    }

    private Long currentTenant() {
        Long tenantId = TenantContext.getTenantId();
        return tenantId == null ? 0L : tenantId;
    }

    private String display(String realName, String username) {
        return StringUtils.hasText(realName) ? realName : username;
    }
}