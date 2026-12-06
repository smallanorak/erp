-- ============================================================
-- 组织初始化：补齐标准业务部门（V22）
--
-- 之前每个账套只有开通时随手建的一两个部门，销售、仓储、财务是空的，
-- 结果是审批链"部门经理"节点对这几个岗位永远解析不到人，只能回落管理员。
--
-- 这里只做增量：销售部 / 仓储部 / 财务部 三个部门挂到该租户的根部门（总部）下，
-- 已存在的同编码部门跳过，不覆盖、不改名、不动已有层级。
-- 部门负责人留空，由管理员在组织架构页指派——负责人是审批链的解析依据，
-- 猜错人比留空更糟。
-- ============================================================

insert into sys_dept (id, tenant_id, parent_id, code, name, sort_no, status,
                      created_at, updated_at, deleted)
select b.base + row_number() over (order by t.tenant_id, d.code) as id,
       t.tenant_id,
       coalesce(hq.id, 0)                                           as parent_id,
       d.code,
       d.name,
       d.sort_no,
       1,
       CURRENT_TIMESTAMP,
       CURRENT_TIMESTAMP,
       0
from (select distinct tenant_id from sys_dept where deleted = 0) t
         cross join (select coalesce(max(id), 0) as base from sys_dept) b
         cross join (
             select 'SAL' as code, '销售部' as name, 20 as sort_no
             union all
             select 'WH', '仓储部', 30
             union all
             select 'FIN', '财务部', 40
         ) d
         left join sys_dept hq
                   on hq.id = (select min(x.id)
                               from sys_dept x
                               where x.tenant_id = t.tenant_id
                                 and x.parent_id = 0
                                 and x.deleted = 0)
where not exists (select 1
                  from sys_dept z
                  where z.tenant_id = t.tenant_id
                    and z.code = d.code
                    and z.deleted = 0);