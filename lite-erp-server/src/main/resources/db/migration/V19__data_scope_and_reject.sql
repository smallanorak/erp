-- ============================================================
-- 数据范围 + 审批细节收敛（V19）
--
-- 1. 数据权限绑定在角色上：ALL / DEPT / SELF 三档。
--    不绑定岗位——岗位只是人事备注（职位名），不是组织归属。
-- 2. 存量库补授权：部门经理要能维护本部门人员，模板只对新租户生效，
--    已经在用的角色不会二次灌默认值，所以这里显式补。
-- 3. 驳回要记录"退到哪一层"，发起人看流转轨迹时能区分
--    "退回上一节点"和"打回整单"。
-- ============================================================

alter table sys_role add column data_scope varchar(16) default 'SELF';

-- 管理员与财务看全量；部门经理看本部门；其余（含新建角色）默认只看自己
update sys_role set data_scope = 'ALL' where code in ('ADMIN', 'FINANCE');
update sys_role set data_scope = 'DEPT' where code = 'DEPT_MANAGER';
update sys_role set data_scope = 'SELF' where data_scope is null;

-- 部门经理：员工管理菜单 + 员工维护动作（范围由 data_scope 在服务层收敛）
insert into sys_role_permission (id, tenant_id, role_id, permission_id, created_at, updated_at, deleted)
select b.base + row_number() over (order by r.id, p.id),
       r.tenant_id, r.id, p.id,
       CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_role r
         join sys_permission p on p.tenant_id = r.tenant_id and p.deleted = 0
    cross join (select coalesce(max(id), 0) as base from sys_role_permission) b
where r.deleted = 0
  and r.code = 'DEPT_MANAGER'
  and p.code in ('menu:staff', 'sys:employee')
  and not exists (select 1
                  from sys_role_permission rp
                  where rp.role_id = r.id
                    and rp.permission_id = p.id);

-- PREV=退回上一节点（默认） INITIATOR=打回整单
alter table wf_task add column reject_mode varchar(16);