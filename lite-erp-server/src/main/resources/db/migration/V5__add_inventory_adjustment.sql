-- V5: 库存调整单（盘盈 / 盘亏）
-- 补上期初建账之外唯一合法的在库修正入口：
-- 盘点差异、报损、样品领用、赠送等场景，此前只能靠红冲业务单据曲线救国。
create table inv_adjustment (
    id             bigint        not null primary key,
    tenant_id      bigint        not null,
    doc_no         varchar(64)   not null,
    adjust_type    varchar(16)   not null,
    warehouse_id   bigint        not null,
    warehouse_name varchar(128),
    adjust_date    date,
    reason         varchar(255),
    total_qty      decimal(18,4) default 0,
    total_amount   decimal(18,2) default 0,
    status         varchar(16)   not null,
    reversed_at    datetime,
    reverse_reason varchar(255),
    remark         varchar(255),
    created_at     datetime,
    updated_at     datetime,
    created_by     bigint,
    updated_by     bigint,
    deleted        tinyint       default 0
);
create index idx_inv_adjust_date on inv_adjustment (tenant_id, adjust_date);
create index idx_inv_adjust_status on inv_adjustment (tenant_id, status);

create table inv_adjustment_item (
    id            bigint        not null primary key,
    tenant_id     bigint        not null,
    adjustment_id bigint        not null,
    material_id   bigint        not null,
    material_code varchar(64),
    material_name varchar(128),
    unit_name     varchar(32),
    qty           decimal(18,4) not null,
    price         decimal(18,4) default 0,
    amount        decimal(18,2) default 0,
    remark        varchar(255),
    created_at    datetime,
    updated_at    datetime,
    created_by    bigint,
    updated_by    bigint,
    deleted       tinyint       default 0
);
create index idx_inv_adjust_item on inv_adjustment_item (adjustment_id);