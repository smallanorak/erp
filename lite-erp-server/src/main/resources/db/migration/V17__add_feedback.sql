-- ============================================================
-- 意见反馈表：智能客服悬浮栏「意见反馈」入口提交的内容。
-- 与 FAQ 问答不同，反馈落 LiteERP 本地库，不依赖 FAQ Platform 是否可达。
-- ============================================================

create table sys_feedback (
    id         bigint        not null primary key,
    tenant_id  bigint        not null,
    type       varchar(32)   not null,
    content    varchar(2000) not null,
    contact    varchar(200),
    status     tinyint       default 0,
    created_at datetime,
    updated_at datetime,
    created_by bigint,
    updated_by bigint,
    deleted    tinyint       default 0
);
create index idx_feedback_tenant on sys_feedback (tenant_id, created_at);
