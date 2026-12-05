-- v1.4.0：把"能真用起来"缺的四件事补齐
-- 退货（采购/销售）、仓库调拨、价税分离与发票台账、批次效期、系统设置
-- 只加表加列，不改既有列，可直接滚动升级

-- ============ 1. 退货 ============

alter table pur_receipt_item add column returned_qty decimal(18,4) default 0;
alter table sal_shipment_item add column returned_qty decimal(18,4) default 0;

create table pur_return (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    doc_no         varchar(64)   not null,
    receipt_id     bigint,
    receipt_no     varchar(64),
    supplier_id    bigint,
    supplier_name  varchar(128),
    warehouse_id   bigint        not null,
    warehouse_name varchar(128),
    return_date    date,
    status         varchar(16)   not null,
    total_amount   decimal(18,2) default 0,
    amount_ex_tax  decimal(18,2) default 0,
    tax_amount     decimal(18,2) default 0,
    remark         varchar(255),
    confirmed_at   datetime,
    reversed_at    datetime,
    reverse_reason varchar(255),
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);

create table pur_return_item (
    id              bigint        not null primary key,
    tenant_id       bigint        not null,
    return_id       bigint        not null,
    receipt_item_id bigint,
    material_id     bigint        not null,
    material_code   varchar(64),
    material_name   varchar(128),
    unit_name       varchar(32),
    batch_no        varchar(64),
    qty             decimal(18,4) not null,
    price           decimal(18,4) default 0,
    amount          decimal(18,2) default 0,
    tax_rate        decimal(5,2)  default 0,
    created_at      datetime,
    updated_at      datetime,
    created_by      bigint,
    updated_by      bigint,
    deleted         tinyint       default 0
);

create table sal_return (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    doc_no         varchar(64)   not null,
    shipment_id    bigint,
    shipment_no    varchar(64),
    customer_id    bigint,
    customer_name  varchar(128),
    warehouse_id   bigint        not null,
    warehouse_name varchar(128),
    return_date    date,
    status         varchar(16)   not null,
    total_amount   decimal(18,2) default 0,
    cost_amount    decimal(18,2) default 0,
    amount_ex_tax  decimal(18,2) default 0,
    tax_amount     decimal(18,2) default 0,
    remark         varchar(255),
    confirmed_at   datetime,
    reversed_at    datetime,
    reverse_reason varchar(255),
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);

create table sal_return_item (
    id               bigint        not null primary key,
    tenant_id        bigint        not null,
    return_id        bigint        not null,
    shipment_item_id bigint,
    material_id      bigint        not null,
    material_code    varchar(64),
    material_name    varchar(128),
    unit_name        varchar(32),
    batch_no         varchar(64),
    qty              decimal(18,4) not null,
    price            decimal(18,4) default 0,
    amount           decimal(18,2) default 0,
    cost_price       decimal(18,4) default 0,
    cost_amount      decimal(18,2) default 0,
    tax_rate         decimal(5,2)  default 0,
    created_at       datetime,
    updated_at       datetime,
    created_by       bigint,
    updated_by       bigint,
    deleted          tinyint       default 0
);

-- ============ 2. 仓库调拨 ============

create table inv_transfer (
    id                bigint        not null primary key,
    tenant_id         bigint        not null,
    doc_no            varchar(64)   not null,
    from_warehouse_id bigint        not null,
    from_warehouse_name varchar(128),
    to_warehouse_id   bigint        not null,
    to_warehouse_name varchar(128),
    transfer_date     date,
    status            varchar(16)   not null,
    total_amount      decimal(18,2) default 0,
    remark            varchar(255),
    confirmed_at      datetime,
    reversed_at       datetime,
    reverse_reason    varchar(255),
    created_at        datetime,
    updated_at        datetime,
    created_by        bigint,
    updated_by        bigint,
    deleted           tinyint       default 0
);

create table inv_transfer_item (
    id            bigint        not null primary key,
    tenant_id     bigint        not null,
    transfer_id   bigint        not null,
    material_id   bigint        not null,
    material_code varchar(64),
    material_name varchar(128),
    unit_name     varchar(32),
    batch_no      varchar(64),
    qty           decimal(18,4) not null,
    unit_cost     decimal(18,4) default 0,
    amount        decimal(18,2) default 0,
    created_at    datetime,
    updated_at    datetime,
    created_by    bigint,
    updated_by    bigint,
    deleted       tinyint       default 0
);

-- ============ 3. 价税分离 + 发票台账 ============

alter table md_material add column tax_rate decimal(5,2) default 13.00;
alter table md_material add column shelf_life_days int default 0;

alter table pur_receipt add column amount_ex_tax decimal(18,2) default 0;
alter table pur_receipt add column tax_amount decimal(18,2) default 0;
alter table sal_shipment add column amount_ex_tax decimal(18,2) default 0;
alter table sal_shipment add column tax_amount decimal(18,2) default 0;
alter table fin_ar_ap add column amount_ex_tax decimal(18,2) default 0;
alter table fin_ar_ap add column tax_amount decimal(18,2) default 0;

create table fin_invoice (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    direction      varchar(8)    not null,
    invoice_type   varchar(16)   default 'SPECIAL',
    invoice_no     varchar(64)   not null,
    invoice_code   varchar(64),
    partner_type   varchar(16)   not null,
    partner_id     bigint,
    partner_name   varchar(128),
    invoice_date   date,
    amount_ex_tax  decimal(18,2) default 0,
    tax_rate       decimal(5,2)  default 0,
    tax_amount     decimal(18,2) default 0,
    total_amount   decimal(18,2) default 0,
    matched_amount decimal(18,2) default 0,
    status         varchar(16)   not null,
    remark         varchar(255),
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);

create table fin_invoice_link (
    id          bigint        not null primary key,
    tenant_id   bigint        not null,
    invoice_id  bigint        not null,
    source_type varchar(32)   not null,
    source_id   bigint        not null,
    source_no   varchar(64),
    amount      decimal(18,2) default 0,
    created_at  datetime,
    updated_at  datetime,
    created_by  bigint,
    updated_by  bigint,
    deleted     tinyint       default 0
);

-- ============ 4. 批次效期 ============

alter table inv_txn add column production_date date;
alter table inv_txn add column expiry_date date;

-- ============ 5. 系统设置（公司抬头、打印配置） ============

create table sys_setting (
    id            bigint        not null primary key,
    tenant_id     bigint        not null,
    setting_key   varchar(64)   not null,
    setting_value varchar(500),
    remark        varchar(255),
    created_at    datetime,
    updated_at    datetime,
    created_by    bigint,
    updated_by    bigint,
    deleted       tinyint       default 0
);

-- ============ 6. 新权限码 ============

insert into sys_permission (id, tenant_id, code, name, module, type, sort_no, created_at, updated_at, deleted) values
(9026, 1, 'pur:return',  '采购退货',   '采购', 'ACTION', 350, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9027, 1, 'sal:return',  '销售退货',   '销售', 'ACTION', 351, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9028, 1, 'inv:transfer','仓库调拨',   '库存', 'ACTION', 352, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9029, 1, 'fin:invoice', '发票台账',   '财务', 'ACTION', 353, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9030, 1, 'rpt:view',    '经营报表',   '系统', 'ACTION', 354, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9031, 1, 'sys:setting', '系统设置',   '系统', 'ACTION', 355, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9032, 1, 'sys:tenant',  '租户管理',   '系统', 'ACTION', 356, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);

-- ============ 7. 索引 ============

create index idx_inv_txn_expiry on inv_txn (tenant_id, expiry_date);
create index idx_pur_return_receipt on pur_return (tenant_id, receipt_id);
create index idx_sal_return_shipment on sal_return (tenant_id, shipment_id);
create index idx_fin_invoice_no on fin_invoice (tenant_id, invoice_no);
create index idx_fin_invoice_link_invoice on fin_invoice_link (tenant_id, invoice_id);
create index idx_sys_setting_key on sys_setting (tenant_id, setting_key);

-- ============ 8. 演示数据：演示物料带税率与效期 ============

update md_material set tax_rate = 13.00 where tenant_id = 1;