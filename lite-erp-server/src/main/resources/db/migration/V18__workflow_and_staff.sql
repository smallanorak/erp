-- ============================================================
-- 组织与审批：部门、员工档案、审批流程定义、审批实例、审批任务
--
-- 这一版把"谁审批"从"换管理员账号再操作一次"升级为可配置流程：
--   单据提交 → 按流程逐节点生成待办 → 节点操作人处理 → 通过后回写单据
--
-- 设计取舍（与 ARCHITECTURE.md 的口径一致）：
-- 1. 不做 BPMN。流程是"一条直线 + 若干顺序节点"，一个业务类型对应
--    一条启用中的流程，条件只有"金额达到 min_amount 才走审批"。
--    分支、并行、会签表达式这类需求留给接入 Flowable 的版本。
-- 2. 节点操作人只有三种：ROLE（某角色全体）、USER（指定人）、
--    DEPT_MANAGER（申请人所在部门的负责人）。三者能覆盖中小企业 90% 的场景，
--    也让"按人/按岗/按组织"这三种审批习惯各自落地。
-- 3. 审批实例与业务单据解耦：wf_instance 只存 biz_type + biz_id + 快照字段，
--    业务表只多一个 PENDING 状态值，不侵入原有单据结构。
-- ============================================================

-- ---------- 组织：部门 ----------
create table sys_dept (
    id             bigint      not null primary key,
    tenant_id      bigint      not null,
    parent_id      bigint      default 0,
    code           varchar(32) not null,
    name           varchar(64) not null,
    leader_user_id bigint,
    leader_name    varchar(64),
    sort_no        int         default 0,
    status         tinyint     default 1,
    remark         varchar(255),
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint     default 0
);
create unique index uk_dept_code on sys_dept (tenant_id, code);
create index idx_dept_parent on sys_dept (tenant_id, parent_id);

-- ---------- 组织：员工档案 ----------
-- user_id 可空：不是每个员工都要登录系统（例如只作为部门负责人出现在审批链里）。
-- dept_name 冗余存一份，是因为员工列表按部门筛选是高频操作，
-- 每次 join 部门表只为取一个名字不划算。
create table sys_employee (
    id         bigint       not null primary key,
    tenant_id  bigint       not null,
    emp_no     varchar(32)  not null,
    name       varchar(64)  not null,
    gender     varchar(8)   default 'M',
    phone      varchar(32),
    email      varchar(128),
    dept_id    bigint,
    dept_name  varchar(64),
    position   varchar(64),
    user_id    bigint,
    hire_date  date,
    status     tinyint      default 1,
    remark     varchar(255),
    created_at datetime,
    updated_at datetime,
    created_by bigint,
    updated_by bigint,
    deleted    tinyint      default 0
);
create unique index uk_emp_no on sys_employee (tenant_id, emp_no);
create index idx_emp_dept on sys_employee (tenant_id, dept_id);
create index idx_emp_user on sys_employee (tenant_id, user_id);

-- ---------- 审批：流程定义 ----------
-- 一个业务类型一条流程，避免"两张流程都能匹配到同一张单"的歧义。
-- min_amount = 0 表示所有单据都走审批；大于 0 时低于该金额直通过账。
create table wf_definition (
    id         bigint        not null primary key,
    tenant_id  bigint        not null,
    code       varchar(32)   not null,
    name       varchar(64)   not null,
    biz_type   varchar(32)   not null,
    min_amount decimal(18,2) default 0,
    enabled    tinyint       default 1,
    remark     varchar(255),
    created_at datetime,
    updated_at datetime,
    created_by bigint,
    updated_by bigint,
    deleted    tinyint       default 0
);
create unique index uk_wf_def_biz on wf_definition (tenant_id, biz_type);

-- ---------- 审批：流程节点 ----------
-- seq_no 从 1 开始，步长 1；operator_value 对 ROLE 存角色码、对 USER 存用户 id、
-- 对 DEPT_MANAGER 留空（运行时按申请人部门解析）。
create table wf_node (
    id             bigint       not null primary key,
    tenant_id      bigint       not null,
    def_id         bigint       not null,
    seq_no         int          not null,
    name           varchar(64)  not null,
    operator_type  varchar(16)  not null,
    operator_value varchar(128),
    operator_label varchar(128),
    approve_mode   varchar(8)   default 'ANY',
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint      default 0
);
create index idx_wf_node_def on wf_node (tenant_id, def_id, seq_no);

-- ---------- 审批：实例 ----------
create table wf_instance (
    id                bigint        not null primary key,
    tenant_id         bigint        not null,
    def_id            bigint        not null,
    def_name          varchar(64),
    biz_type          varchar(32)   not null,
    biz_id            bigint        not null,
    biz_no            varchar(64),
    title             varchar(128),
    amount            decimal(18,2),
    applicant_id      bigint,
    applicant_name    varchar(64),
    status            varchar(16)   not null,
    current_seq       int,
    current_node_name varchar(64),
    finished_at       datetime,
    created_at        datetime,
    updated_at        datetime,
    created_by        bigint,
    updated_by        bigint,
    deleted           tinyint       default 0
);
create index idx_wf_inst_biz on wf_instance (tenant_id, biz_type, biz_id);
create index idx_wf_inst_applicant on wf_instance (tenant_id, applicant_id, status);

-- ---------- 审批：任务（一个节点可能落到多个人头上）----------
create table wf_task (
    id             bigint       not null primary key,
    tenant_id      bigint       not null,
    instance_id    bigint       not null,
    node_id        bigint,
    seq_no         int,
    node_name      varchar(64),
    assignee_id    bigint       not null,
    assignee_name  varchar(64),
    status         varchar(16)  not null,
    comment        varchar(255),
    handled_at     datetime,
    handled_by     bigint,
    handled_by_name varchar(64),
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint      default 0
);
create index idx_wf_task_assignee on wf_task (tenant_id, assignee_id, status);
create index idx_wf_task_instance on wf_task (tenant_id, instance_id);

-- ---------- 权限字典：审批与组织 ----------
-- 主键不写死：租户开通时 AdminProvision 会按 max(id)+1 补权限字典，
-- 生产库里 9040 之后的 id 可能已经被占用。这里按当前最大值顺延，
-- 并跳过已存在的权限码，保证同一份脚本在空库和存量库上都能跑。
insert into sys_permission (id, tenant_id, code, name, module, type, sort_no, created_at, updated_at, deleted)
select b.base + t.rn, 1, t.code, t.name, t.module, t.type, t.sort_no, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from (select coalesce(max(id), 0) as base from sys_permission) b
cross join (
    select 1 as rn, 'menu:workflow' as code, '审批中心' as name, '审批' as module, 'MENU' as type, 80 as sort_no
    union all select 2, 'menu:staff', '组织架构', '系统', 'MENU', 90
    union all select 3, 'wf:submit', '提交审批', '审批', 'ACTION', 400
    union all select 4, 'wf:approve', '审批单据', '审批', 'ACTION', 401
    union all select 5, 'wf:config', '流程配置', '审批', 'ACTION', 402
    union all select 6, 'sys:employee', '员工档案', '系统', 'ACTION', 403
    union all select 7, 'sys:dept', '部门维护', '系统', 'ACTION', 404
) t
where not exists (select 1 from sys_permission p where p.tenant_id = 1 and p.code = t.code);

-- ---------- 演示租户的部门（只给 tenant 1）----------
insert into sys_dept (id, tenant_id, parent_id, code, name, leader_user_id, leader_name, sort_no, status, created_at, updated_at, deleted)
select 18001, 1, 0, 'GM', '总经办', u.id, u.real_name, 10, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_user u where u.username = 'admin' and u.deleted = 0;
insert into sys_dept (id, tenant_id, parent_id, code, name, leader_user_id, leader_name, sort_no, status, created_at, updated_at, deleted)
select 18002, 1, 0, 'PUR', '采购部', u.id, u.real_name, 20, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_user u where u.username = 'purchase01' and u.deleted = 0;
insert into sys_dept (id, tenant_id, parent_id, code, name, leader_user_id, leader_name, sort_no, status, created_at, updated_at, deleted)
select 18003, 1, 0, 'SAL', '销售部', u.id, u.real_name, 30, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_user u where u.username = 'sales01' and u.deleted = 0;
insert into sys_dept (id, tenant_id, parent_id, code, name, leader_user_id, leader_name, sort_no, status, created_at, updated_at, deleted)
select 18004, 1, 0, 'WH', '仓储部', u.id, u.real_name, 40, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_user u where u.username = 'warehouse01' and u.deleted = 0;
insert into sys_dept (id, tenant_id, parent_id, code, name, leader_user_id, leader_name, sort_no, status, created_at, updated_at, deleted)
select 18005, 1, 0, 'FIN', '财务部', u.id, u.real_name, 50, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_user u where u.username = 'finance01' and u.deleted = 0;

-- 演示租户的员工档案：按账号逐个补，账号不存在就跳过（生产库不一定有这些演示账号）
insert into sys_employee (id, tenant_id, emp_no, name, gender, phone, dept_id, dept_name, position, user_id, hire_date, status, created_at, updated_at, deleted)
select 18101, 1, 'EMP0001', u.real_name, 'M', u.phone, 18001, '总经办', '系统管理员', u.id, '2024-01-01', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_user u where u.username = 'admin' and u.deleted = 0;
insert into sys_employee (id, tenant_id, emp_no, name, gender, phone, dept_id, dept_name, position, user_id, hire_date, status, created_at, updated_at, deleted)
select 18102, 1, 'EMP0002', u.real_name, 'M', u.phone, 18002, '采购部', '采购主管', u.id, '2024-03-01', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_user u where u.username = 'purchase01' and u.deleted = 0;
insert into sys_employee (id, tenant_id, emp_no, name, gender, phone, dept_id, dept_name, position, user_id, hire_date, status, created_at, updated_at, deleted)
select 18103, 1, 'EMP0003', u.real_name, 'F', u.phone, 18003, '销售部', '销售主管', u.id, '2024-03-01', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_user u where u.username = 'sales01' and u.deleted = 0;
insert into sys_employee (id, tenant_id, emp_no, name, gender, phone, dept_id, dept_name, position, user_id, hire_date, status, created_at, updated_at, deleted)
select 18104, 1, 'EMP0004', u.real_name, 'M', u.phone, 18004, '仓储部', '仓管', u.id, '2024-03-01', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_user u where u.username = 'warehouse01' and u.deleted = 0;
insert into sys_employee (id, tenant_id, emp_no, name, gender, phone, dept_id, dept_name, position, user_id, hire_date, status, created_at, updated_at, deleted)
select 18105, 1, 'EMP0005', u.real_name, 'F', u.phone, 18005, '财务部', '会计', u.id, '2024-03-01', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0
from sys_user u where u.username = 'finance01' and u.deleted = 0;

-- ---------- 演示租户的默认流程：采购订单、销售订单各一条，单节点部门经理审批 ----------
-- 默认启用：新用户一进来就能看到"提交审批 → 经理待办"的完整闭环。
-- 不需要审批的租户在「审批中心 → 流程配置」里停用即可，停用后恢复直通确认。
insert into wf_definition (id, tenant_id, code, name, biz_type, min_amount, enabled, remark, created_at, updated_at, deleted) values
(18201, 1, 'WF-PUR-ORDER', '采购订单审批', 'PUR_ORDER', 0, 1, '默认单节点：申请人所在部门经理审批', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(18202, 1, 'WF-SAL-ORDER', '销售订单审批', 'SAL_ORDER', 0, 1, '默认单节点：申请人所在部门经理审批', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);

insert into wf_node (id, tenant_id, def_id, seq_no, name, operator_type, operator_value, operator_label, approve_mode, created_at, updated_at, deleted) values
(18211, 1, 18201, 1, '部门经理审批', 'DEPT_MANAGER', null, '申请人所在部门负责人', 'ANY', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(18212, 1, 18202, 1, '部门经理审批', 'DEPT_MANAGER', null, '申请人所在部门负责人', 'ANY', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
