-- ============================================================
-- 权限码模型：角色 → 权限码 → 菜单/动作
--
-- 之前只有角色（ADMIN / PURCHASER / ...），登录后任意账号都能核销、
-- 能红冲，谈不上职责分离。这次把权限细化到「动作」粒度：
-- 仓管能出入库但不能核销，会计能核销但不能改商品档案。
--
-- 角色与权限的关联不在这里插：角色由 AdminInitializer 在启动时创建，
-- Flyway 迁移跑在它之前，此时 sys_role 还是空的。
-- 内置角色的默认授权由 AdminInitializer.ensureRolePermissions() 补齐，
-- 这样老库升级和全新安装走的是同一段逻辑。
-- ============================================================

create table sys_permission (
    id         bigint      not null primary key,
    tenant_id  bigint      not null,
    code       varchar(64) not null,
    name       varchar(64) not null,
    module     varchar(32) not null,
    type       varchar(16) not null,
    sort_no    int         default 0,
    created_at datetime,
    updated_at datetime,
    created_by bigint,
    updated_by bigint,
    deleted    tinyint     default 0
);
create unique index uk_perm_code on sys_permission (tenant_id, code);
create index idx_perm_module on sys_permission (tenant_id, module);

create table sys_role_permission (
    id            bigint not null primary key,
    tenant_id     bigint not null,
    role_id       bigint not null,
    permission_id bigint not null,
    created_at    datetime,
    updated_at    datetime,
    created_by    bigint,
    updated_by    bigint,
    deleted       tinyint default 0
);
create unique index uk_role_perm on sys_role_permission (role_id, permission_id);
create index idx_role_perm_role on sys_role_permission (role_id);

-- 权限字典：菜单 7 个 + 动作 15 个。
-- 动作码用「域:对象:动作」三段，读起来就是一句话，便于在 Controller 上对照。
insert into sys_permission (id, tenant_id, code, name, module, type, sort_no, created_at, updated_at, deleted) values
(9001, 1, 'menu:dashboard',  '工作台',   '工作台',   'MENU', 10, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9002, 1, 'menu:masterdata', '基础档案', '基础档案', 'MENU', 20, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9003, 1, 'menu:purchase',   '采购管理', '采购',     'MENU', 30, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9004, 1, 'menu:sales',      '销售管理', '销售',     'MENU', 40, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9005, 1, 'menu:inventory',  '库存管理', '库存',     'MENU', 50, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9006, 1, 'menu:finance',    '往来账',   '财务',     'MENU', 60, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9007, 1, 'menu:system',     '系统设置', '系统',     'MENU', 70, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9010, 1, 'md:edit',         '维护基础档案', '基础档案', 'ACTION', 100, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9011, 1, 'pur:order',       '采购订单',   '采购',   'ACTION', 110, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9012, 1, 'pur:receipt',     '采购入库',   '采购',   'ACTION', 120, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9013, 1, 'pur:reverse',     '采购入库红冲', '采购', 'ACTION', 130, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9014, 1, 'sal:order',       '销售订单',   '销售',   'ACTION', 140, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9015, 1, 'sal:shipment',    '销售出库',   '销售',   'ACTION', 150, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9016, 1, 'sal:reverse',     '销售出库红冲', '销售', 'ACTION', 160, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9017, 1, 'inv:view',        '库存查询',   '库存',   'ACTION', 170, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9018, 1, 'inv:adjust',      '库存调整',   '库存',   'ACTION', 180, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9019, 1, 'fin:view',        '往来账查询', '财务',   'ACTION', 190, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9020, 1, 'fin:settle',      '收付款核销', '财务',   'ACTION', 200, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9021, 1, 'fin:reverse',     '反核销',     '财务',   'ACTION', 210, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9022, 1, 'sys:user',        '用户管理',   '系统',   'ACTION', 220, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9023, 1, 'sys:role',        '角色与权限', '系统',   'ACTION', 230, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9024, 1, 'sys:audit',       '审计日志',   '系统',   'ACTION', 240, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9025, 1, 'fin:opening',     '期初往来导入', '财务', 'ACTION', 250, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);