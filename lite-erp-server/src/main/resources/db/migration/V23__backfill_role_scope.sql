-- ============================================================
-- 回填内置角色的数据范围（V23）
--
-- 问题来源：sys_role.data_scope 的列默认值是 SELF，而开通租户时
-- TenantProvisionService 插角色的语句没有写这一列。结果凡是走"新建租户 /
-- 补建内置角色"路径创建的部门经理，数据范围都是 SELF：
-- 能进组织架构页（有 sys:employee），但员工列表只看得到自己，
-- 表现成"查不到人 / 像没有权限"。线上 DEPT_MANAGER 就是这种情况。
--
-- 只回填仍是默认值 SELF 的行，管理员手工改过的不动。
-- 代码侧已同步修好模板，新租户不再依赖本脚本。
-- ============================================================

update sys_role set data_scope = 'DEPT'
where code = 'DEPT_MANAGER' and data_scope = 'SELF' and deleted = 0;

update sys_role set data_scope = 'ALL'
where code in ('ADMIN', 'FINANCE') and data_scope = 'SELF' and deleted = 0;