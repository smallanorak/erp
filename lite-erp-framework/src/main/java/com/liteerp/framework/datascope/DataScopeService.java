package com.liteerp.framework.datascope;

import com.liteerp.common.context.TenantContext;
import com.liteerp.framework.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据范围判定。
 *
 * <p>放在 framework 而不是 system：报表在 finance 模块，人事在 system 模块，
 * 两处都要判断"这个账号能看到多大范围"，规则只能有一份。</p>
 *
 * <p>数据权限绑定在角色上（{@code sys_role.data_scope}），一个人挂多个角色时取最宽的一档——
 * 多兼一个角色反而看得更少，是明显的反直觉。三档：ALL 本租户全部、DEPT 本部门、SELF 本人。</p>
 */
@Service
@RequiredArgsConstructor
public class DataScopeService {

    public static final String ALL = "ALL";
    public static final String DEPT = "DEPT";
    public static final String SELF = "SELF";

    private final JdbcTemplate jdbcTemplate;

    public String currentScope() {
        Long userId = SecurityUtils.currentUserId();
        if (userId == null) {
            return SELF;
        }
        Long tenantId = currentTenant();

        List<Integer> admin = jdbcTemplate.query(
                "select is_admin from sys_user where id = ? and tenant_id = ? and deleted = 0",
                (rs, i) -> (Integer) rs.getObject(1), userId, tenantId);
        if (!admin.isEmpty() && admin.get(0) != null && admin.get(0) == 1) {
            return ALL;
        }

        List<Integer> weight = jdbcTemplate.query("""
                        select max(case r.data_scope when 'ALL' then 3 when 'DEPT' then 2 else 1 end)
                        from sys_user_role ur
                                 join sys_role r on r.id = ur.role_id and r.deleted = 0
                        where ur.user_id = ? and ur.tenant_id = ? and ur.deleted = 0
                        """,
                (rs, i) -> (Integer) rs.getObject(1), userId, tenantId);
        if (weight.isEmpty() || weight.get(0) == null) {
            return SELF;
        }
        return switch (weight.get(0)) {
            case 3 -> ALL;
            case 2 -> DEPT;
            default -> SELF;
        };
    }

    public Long currentDeptId() {
        Long userId = SecurityUtils.currentUserId();
        if (userId == null) {
            return null;
        }
        // 在职优先、再按 id 稳定排序：账号若有多条档案，不能每次取到不同的部门
        List<Long> depts = jdbcTemplate.query("""
                        select dept_id from sys_employee
                        where user_id = ? and tenant_id = ? and deleted = 0 and dept_id is not null
                        order by status desc, id asc
                        limit 1
                        """,
                (rs, i) -> (Long) rs.getObject(1), userId, currentTenant());
        return depts.isEmpty() ? null : depts.get(0);
    }

    public boolean isAll() {
        return ALL.equals(currentScope());
    }

    /**
     * 单据类报表的归属过滤：SELF 看自己创建的，DEPT 看本部门成员创建的。
     * 返回 null 表示不加条件（ALL）。
     *
     * <p>返回的是"可见的创建人 id 列表"，而不是拼 SQL 片段：
     * 报表 SQL 里表别名各不相同，拼字符串很容易漏改一处，交给调用方绑定参数更稳。</p>
     */
    public List<Long> visibleCreatorIds() {
        String scope = currentScope();
        if (ALL.equals(scope)) {
            return null;
        }
        Long me = SecurityUtils.currentUserId();
        if (SELF.equals(scope)) {
            return List.of(me);
        }
        Long deptId = currentDeptId();
        if (deptId == null) {
            return List.of(me);
        }
        // 部门主管看"本部门 + 下级部门"：只算直属部门的话，建了部门树以后
        // 主管看不到下属部门的单据，部门层级形同虚设
        List<Long> deptIds = subtreeDeptIds(deptId);
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < deptIds.size(); i++) {
            in.append(i == 0 ? "?" : ", ?");
        }
        List<Object> args = new ArrayList<>();
        args.add(currentTenant());
        args.addAll(deptIds);
        List<Long> ids = jdbcTemplate.query(
                "select distinct user_id from sys_employee "
                        + "where tenant_id = ? and user_id is not null and deleted = 0 and status = 1 "
                        + "and dept_id in (" + in + ")",
                (rs, i) -> (Long) rs.getObject(1), args.toArray());
        if (!ids.contains(me)) {
            ids = new ArrayList<>(ids);
            ids.add(me);
        }
        return ids;
    }

    /** 部门子树（含自己）。部门是小表，一次查全量在内存里向下展开，比递归查库快。 */
    private List<Long> subtreeDeptIds(Long rootId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "select id, parent_id from sys_dept where tenant_id = ? and deleted = 0",
                currentTenant());
        Map<Long, List<Long>> children = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Long id = ((Number) row.get("id")).longValue();
            Object parent = row.get("parent_id");
            Long parentId = parent == null ? 0L : ((Number) parent).longValue();
            children.computeIfAbsent(parentId, k -> new ArrayList<>()).add(id);
        }
        List<Long> result = new ArrayList<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(rootId);
        while (!queue.isEmpty() && result.size() < 500) {
            Long current = queue.poll();
            if (result.contains(current)) {
                continue;
            }
            result.add(current);
            queue.addAll(children.getOrDefault(current, List.of()));
        }
        return result.isEmpty() ? List.of(rootId) : result;
    }

    private Long currentTenant() {
        Long tenantId = TenantContext.getTenantId();
        return tenantId == null ? 0L : tenantId;
    }
}