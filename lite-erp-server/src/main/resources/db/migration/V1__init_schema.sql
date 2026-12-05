-- ============================================================
-- LiteERP 初始化建表脚本
-- 兼容 MySQL 8 与 H2(MySQL 模式)：不使用 ENGINE / 行内 COMMENT 等方言
-- 约定：所有业务表带 tenant_id，所有删除均为逻辑删除
-- ============================================================

-- ---------- 系统域 ----------
create table sys_tenant (
    id            bigint       not null primary key,
    code          varchar(32)  not null,
    name          varchar(128) not null,
    status        tinyint      default 1,
    plan          varchar(32)  default 'STANDARD',
    expire_at     datetime,
    contact_name  varchar(64),
    contact_phone varchar(32),
    created_at    datetime,
    updated_at    datetime,
    created_by    bigint,
    updated_by    bigint,
    deleted       tinyint      default 0
);
create unique index uk_tenant_code on sys_tenant (code);

create table sys_user (
    id         bigint       not null primary key,
    tenant_id  bigint       not null,
    username   varchar(32)  not null,
    password   varchar(100) not null,
    real_name  varchar(64),
    phone      varchar(32),
    email      varchar(128),
    status     tinyint      default 1,
    is_admin   tinyint      default 0,
    created_at datetime,
    updated_at datetime,
    created_by bigint,
    updated_by bigint,
    deleted    tinyint      default 0
);
-- 登录不区分租户，账号必须全局唯一
create unique index uk_user_username on sys_user (username);
create index idx_user_tenant on sys_user (tenant_id);

create table sys_role (
    id         bigint       not null primary key,
    tenant_id  bigint       not null,
    code       varchar(32)  not null,
    name       varchar(64)  not null,
    remark     varchar(255),
    created_at datetime,
    updated_at datetime,
    created_by bigint,
    updated_by bigint,
    deleted    tinyint      default 0
);
create index idx_role_tenant on sys_role (tenant_id);

create table sys_user_role (
    id         bigint not null primary key,
    tenant_id  bigint not null,
    user_id    bigint not null,
    role_id    bigint not null,
    created_at datetime,
    updated_at datetime,
    created_by bigint,
    updated_by bigint,
    deleted    tinyint default 0
);
create index idx_user_role_user on sys_user_role (user_id);

-- 单据号序列：按 租户 + 前缀 + 日期 递增
create table sys_seq (
    tenant_id bigint      not null,
    seq_key   varchar(64) not null,
    seq_val   bigint      not null default 0,
    primary key (tenant_id, seq_key)
);

create table sys_audit_log (
    id          bigint        not null primary key,
    tenant_id   bigint,
    user_id     bigint,
    username    varchar(64),
    module      varchar(64),
    action      varchar(128),
    target      varchar(255),
    request_uri varchar(255),
    request_ip  varchar(64),
    params      varchar(2000),
    success     tinyint default 1,
    error_msg   varchar(1000),
    cost_ms     bigint,
    created_at  datetime
);
create index idx_audit_tenant_time on sys_audit_log (tenant_id, created_at);

-- ---------- 主数据域 ----------
create table md_unit (
    id         bigint      not null primary key,
    tenant_id  bigint      not null,
    code       varchar(32) not null,
    name       varchar(32) not null,
    status     tinyint default 1,
    created_at datetime,
    updated_at datetime,
    created_by bigint,
    updated_by bigint,
    deleted    tinyint default 0
);

create table md_material (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    code           varchar(64)   not null,
    name           varchar(128)  not null,
    spec           varchar(255),
    category       varchar(64),
    unit_id        bigint,
    unit_name      varchar(32),
    barcode        varchar(64),
    purchase_price decimal(18,2) default 0,
    sale_price     decimal(18,2) default 0,
    safety_stock   decimal(18,4) default 0,
    status         tinyint       default 1,
    remark         varchar(255),
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);
create unique index uk_material_code on md_material (tenant_id, code);

create table md_customer (
    id           bigint        not null primary key,
    tenant_id    bigint        not null,
    code         varchar(64)   not null,
    name         varchar(128)  not null,
    contact      varchar(64),
    phone        varchar(32),
    address      varchar(255),
    credit_limit decimal(18,2) default 0,
    status       tinyint       default 1,
    remark       varchar(255),
    created_at   datetime,
    updated_at   datetime,
    created_by   bigint,
    updated_by   bigint,
    deleted      tinyint       default 0
);
create unique index uk_customer_code on md_customer (tenant_id, code);

create table md_supplier (
    id           bigint       not null primary key,
    tenant_id    bigint       not null,
    code         varchar(64)  not null,
    name         varchar(128) not null,
    contact      varchar(64),
    phone        varchar(32),
    address      varchar(255),
    bank_name    varchar(128),
    bank_account varchar(64),
    status       tinyint      default 1,
    remark       varchar(255),
    created_at   datetime,
    updated_at   datetime,
    created_by   bigint,
    updated_by   bigint,
    deleted      tinyint      default 0
);
create unique index uk_supplier_code on md_supplier (tenant_id, code);

create table md_warehouse (
    id         bigint       not null primary key,
    tenant_id  bigint       not null,
    code       varchar(64)  not null,
    name       varchar(128) not null,
    address    varchar(255),
    manager    varchar(64),
    phone      varchar(32),
    status     tinyint      default 1,
    remark     varchar(255),
    created_at datetime,
    updated_at datetime,
    created_by bigint,
    updated_by bigint,
    deleted    tinyint      default 0
);
create unique index uk_warehouse_code on md_warehouse (tenant_id, code);

-- ---------- 库存域 ----------
create table inv_stock (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    warehouse_id   bigint        not null,
    warehouse_name varchar(128),
    material_id    bigint        not null,
    material_code  varchar(64),
    material_name  varchar(128),
    unit_name      varchar(32),
    qty            decimal(18,4) not null default 0,
    locked_qty     decimal(18,4) not null default 0,
    avg_cost       decimal(18,4) not null default 0,
    last_txn_at    datetime,
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);
-- 并发建账依赖这个唯一键做兜底
create unique index uk_stock_wh_material on inv_stock (tenant_id, warehouse_id, material_id);

create table inv_txn (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    doc_no         varchar(64),
    biz_type       varchar(32)   not null,
    direction      tinyint       not null,
    warehouse_id   bigint        not null,
    warehouse_name varchar(128),
    material_id    bigint        not null,
    material_code  varchar(64),
    material_name  varchar(128),
    unit_name      varchar(32),
    qty            decimal(18,4) not null,
    before_qty     decimal(18,4),
    after_qty      decimal(18,4),
    unit_cost      decimal(18,4),
    amount         decimal(18,2),
    ref_type       varchar(32),
    ref_id         bigint,
    remark         varchar(255),
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);
create index idx_txn_material on inv_txn (tenant_id, material_id, created_at);
create index idx_txn_doc on inv_txn (tenant_id, doc_no);

-- ---------- 往来账域 ----------
create table fin_ar_ap (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    doc_no         varchar(64)   not null,
    type           varchar(8)    not null,
    partner_type   varchar(16)   not null,
    partner_id     bigint        not null,
    partner_name   varchar(128),
    source_type    varchar(32),
    source_id      bigint,
    source_no      varchar(64),
    amount         decimal(18,2) not null,
    settled_amount decimal(18,2) not null default 0,
    balance        decimal(18,2) not null default 0,
    status         varchar(16)   not null,
    biz_date       date,
    due_date       date,
    remark         varchar(255),
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);
create index idx_arap_partner on fin_ar_ap (tenant_id, partner_id, status);
create index idx_arap_source on fin_ar_ap (tenant_id, source_type, source_id);

create table fin_settlement (
    id           bigint        not null primary key,
    tenant_id    bigint        not null,
    doc_no       varchar(64)   not null,
    type         varchar(16)   not null,
    partner_type varchar(16),
    partner_id   bigint,
    partner_name varchar(128),
    amount       decimal(18,2) not null,
    method       varchar(16),
    settle_date  date,
    status       varchar(16),
    remark       varchar(255),
    created_at   datetime,
    updated_at   datetime,
    created_by   bigint,
    updated_by   bigint,
    deleted      tinyint       default 0
);
create index idx_settlement_date on fin_settlement (tenant_id, settle_date);

create table fin_settlement_item (
    id            bigint        not null primary key,
    tenant_id     bigint        not null,
    settlement_id bigint        not null,
    ar_ap_id      bigint        not null,
    amount        decimal(18,2) not null,
    created_at    datetime,
    updated_at    datetime,
    created_by    bigint,
    updated_by    bigint,
    deleted       tinyint       default 0
);
create index idx_settle_item on fin_settlement_item (settlement_id);

-- ---------- 采购域 ----------
create table pur_order (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    doc_no         varchar(64)   not null,
    supplier_id    bigint        not null,
    supplier_name  varchar(128),
    order_date     date,
    expect_date    date,
    warehouse_id   bigint,
    warehouse_name varchar(128),
    status         varchar(16)   not null,
    total_amount   decimal(18,2) default 0,
    remark         varchar(255),
    confirmed_at   datetime,
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);
create index idx_pur_order_date on pur_order (tenant_id, order_date);
create unique index uk_pur_order_no on pur_order (tenant_id, doc_no);

create table pur_order_item (
    id            bigint        not null primary key,
    tenant_id     bigint        not null,
    order_id      bigint        not null,
    material_id   bigint        not null,
    material_code varchar(64),
    material_name varchar(128),
    unit_name     varchar(32),
    qty           decimal(18,4) not null,
    received_qty  decimal(18,4) not null default 0,
    price         decimal(18,4) not null default 0,
    amount        decimal(18,2) not null default 0,
    remark        varchar(255),
    created_at    datetime,
    updated_at    datetime,
    created_by    bigint,
    updated_by    bigint,
    deleted       tinyint       default 0
);
create index idx_pur_item_order on pur_order_item (order_id);

create table pur_receipt (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    doc_no         varchar(64)   not null,
    order_id       bigint,
    order_no       varchar(64),
    supplier_id    bigint,
    supplier_name  varchar(128),
    warehouse_id   bigint        not null,
    warehouse_name varchar(128),
    receipt_date   date,
    status         varchar(16)   not null,
    total_amount   decimal(18,2) default 0,
    remark         varchar(255),
    confirmed_at   datetime,
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);
create index idx_pur_receipt_order on pur_receipt (tenant_id, order_id);
create unique index uk_pur_receipt_no on pur_receipt (tenant_id, doc_no);

create table pur_receipt_item (
    id            bigint        not null primary key,
    tenant_id     bigint        not null,
    receipt_id    bigint        not null,
    order_item_id bigint,
    material_id   bigint        not null,
    material_code varchar(64),
    material_name varchar(128),
    unit_name     varchar(32),
    qty           decimal(18,4) not null,
    price         decimal(18,4) not null default 0,
    amount        decimal(18,2) not null default 0,
    created_at    datetime,
    updated_at    datetime,
    created_by    bigint,
    updated_by    bigint,
    deleted       tinyint       default 0
);
create index idx_pur_receipt_item on pur_receipt_item (receipt_id);

-- ---------- 销售域 ----------
create table sal_order (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    doc_no         varchar(64)   not null,
    customer_id    bigint        not null,
    customer_name  varchar(128),
    order_date     date,
    delivery_date  date,
    warehouse_id   bigint,
    warehouse_name varchar(128),
    status         varchar(16)   not null,
    total_amount   decimal(18,2) default 0,
    remark         varchar(255),
    confirmed_at   datetime,
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);
create index idx_sal_order_date on sal_order (tenant_id, order_date);
create unique index uk_sal_order_no on sal_order (tenant_id, doc_no);

create table sal_order_item (
    id            bigint        not null primary key,
    tenant_id     bigint        not null,
    order_id      bigint        not null,
    material_id   bigint        not null,
    material_code varchar(64),
    material_name varchar(128),
    unit_name     varchar(32),
    qty           decimal(18,4) not null,
    shipped_qty   decimal(18,4) not null default 0,
    price         decimal(18,4) not null default 0,
    amount        decimal(18,2) not null default 0,
    remark        varchar(255),
    created_at    datetime,
    updated_at    datetime,
    created_by    bigint,
    updated_by    bigint,
    deleted       tinyint       default 0
);
create index idx_sal_item_order on sal_order_item (order_id);

create table sal_shipment (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    doc_no         varchar(64)   not null,
    order_id       bigint,
    order_no       varchar(64),
    customer_id    bigint,
    customer_name  varchar(128),
    warehouse_id   bigint        not null,
    warehouse_name varchar(128),
    shipment_date  date,
    status         varchar(16)   not null,
    total_amount   decimal(18,2) default 0,
    cost_amount    decimal(18,2) default 0,
    remark         varchar(255),
    confirmed_at   datetime,
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);
create index idx_sal_shipment_order on sal_shipment (tenant_id, order_id);
create unique index uk_sal_shipment_no on sal_shipment (tenant_id, doc_no);

create table sal_shipment_item (
    id            bigint        not null primary key,
    tenant_id     bigint        not null,
    shipment_id   bigint        not null,
    order_item_id bigint,
    material_id   bigint        not null,
    material_code varchar(64),
    material_name varchar(128),
    unit_name     varchar(32),
    qty           decimal(18,4) not null,
    price         decimal(18,4) not null default 0,
    amount        decimal(18,2) not null default 0,
    cost_amount   decimal(18,2) default 0,
    created_at    datetime,
    updated_at    datetime,
    created_by    bigint,
    updated_by    bigint,
    deleted       tinyint       default 0
);
create index idx_sal_shipment_item on sal_shipment_item (shipment_id);