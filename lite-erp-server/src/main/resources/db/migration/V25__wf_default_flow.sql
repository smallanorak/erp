-- ============================================================
-- 默认审批流补齐（V25）
--
-- 背景：V18 只给租户 1 建了采购/销售各一条单节点流程，销售流程的「财务复核」
-- 一直是本地用接口配出来的，没有进迁移。新租户开通时更是连流程都没有，
-- 提交单据直接落"无流程可走"的坑里。
--
-- 这里做三件事，全部是"缺了才补"，不动任何定制过的流程：
--   1. 没有采购/销售流程的租户，补一条定义
--   2. 定义建出来但一个节点都没有的，补默认节点
--   3. 销售流程仍是"单节点：部门经理"的，追加第二级财务复核（按角色 FINANCE，
--      不指定具体某个人，换会计不用改流程）
--
-- 财务复核只认单节点标准形态：管理员自己改成两级以上、或首节点换成指定人/角色的，
-- 一律跳过——流程已经被人为设计过，迁移不替人做决定。
-- ============================================================

-- ---------- 1. 补流程定义 ----------
insert into wf_definition (id, tenant_id, code, name, biz_type, min_amount, enabled, remark,
                           created_at, updated_at, deleted)
select b.base + row_number() over (order by t.id, v.biz_type) as id,
       t.id,
       v.code,
       v.name,
       v.biz_type,
       0,
       1,
       v.remark,
       CURRENT_TIMESTAMP,
       CURRENT_TIMESTAMP,
       0
from sys_tenant t
         cross join (select coalesce(max(id), 0) as base from wf_definition) b
         cross join (
             select 'WF-PUR-ORDER' as code,
                    '采购订单审批' as name,
                    'PUR_ORDER' as biz_type,
                    '默认单节点：申请人所在部门经理审批' as remark
             union all
             select 'WF-SAL-ORDER', '销售订单审批', 'SAL_ORDER',
                    '两级：部门经理 → 财务复核（确认信用额度与回款条件）'
         ) v
where t.deleted = 0
  and not exists (select 1
                  from wf_definition d
                  where d.tenant_id = t.id
                    and d.biz_type = v.biz_type);

-- ---------- 2a. 空流程补节点：销售（两级） ----------
insert into wf_node (id, tenant_id, def_id, seq_no, name, operator_type, operator_value, operator_label,
                     approve_mode, created_at, updated_at, deleted)
select b.base + row_number() over (order by d.id, n.seq_no) as id,
       d.tenant_id,
       d.id,
       n.seq_no,
       n.name,
       n.operator_type,
       n.operator_value,
       n.operator_label,
       'ANY',
       CURRENT_TIMESTAMP,
       CURRENT_TIMESTAMP,
       0
from wf_definition d
         cross join (select coalesce(max(id), 0) as base from wf_node) b
         cross join (
             select 1 as seq_no, '部门经理审批' as name, 'DEPT_MANAGER' as operator_type,
                    null as operator_value, '申请人所在部门负责人' as operator_label
             union all
             select 2, '财务复核', 'ROLE', 'FINANCE', '角色：财务'
         ) n
where d.biz_type = 'SAL_ORDER'
  and d.deleted = 0
  and not exists (select 1 from wf_node x where x.def_id = d.id and x.deleted = 0);

-- ---------- 2b. 空流程补节点：采购（单级） ----------
insert into wf_node (id, tenant_id, def_id, seq_no, name, operator_type, operator_value, operator_label,
                     approve_mode, created_at, updated_at, deleted)
select b.base + row_number() over (order by d.id) as id,
       d.tenant_id,
       d.id,
       1,
       '部门经理审批',
       'DEPT_MANAGER',
       null,
       '申请人所在部门负责人',
       'ANY',
       CURRENT_TIMESTAMP,
       CURRENT_TIMESTAMP,
       0
from wf_definition d
         cross join (select coalesce(max(id), 0) as base from wf_node) b
where d.biz_type = 'PUR_ORDER'
  and d.deleted = 0
  and not exists (select 1 from wf_node x where x.def_id = d.id and x.deleted = 0);

-- ---------- 3. 单节点销售流程追加财务复核 ----------
insert into wf_node (id, tenant_id, def_id, seq_no, name, operator_type, operator_value, operator_label,
                     approve_mode, created_at, updated_at, deleted)
select b.base + row_number() over (order by d.id) as id,
       d.tenant_id,
       d.id,
       2,
       '财务复核',
       'ROLE',
       'FINANCE',
       '角色：财务',
       'ANY',
       CURRENT_TIMESTAMP,
       CURRENT_TIMESTAMP,
       0
from wf_definition d
         cross join (select coalesce(max(id), 0) as base from wf_node) b
where d.biz_type = 'SAL_ORDER'
  and d.deleted = 0
  and (select count(1) from wf_node x where x.def_id = d.id and x.deleted = 0) = 1
  and exists (select 1
              from wf_node x
              where x.def_id = d.id and x.seq_no = 1 and x.operator_type = 'DEPT_MANAGER' and x.deleted = 0)
  and not exists (select 1 from wf_node x where x.def_id = d.id and x.seq_no = 2 and x.deleted = 0);