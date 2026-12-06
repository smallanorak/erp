-- ============================================================
-- 智能助手接入：租户级动态配置 + 本地话术
--
-- 背景：FAQ Platform 改为「先在平台注册账号 → 申请 appId/appSecret → 再配置调用」，
-- 凭据由平台签发，不能像以前那样写在环境变量里跟着镜像走。凭据要能在后台改、
-- 改完立刻生效，所以落库。
--
-- 设计取舍：
-- 1. 一个租户一行（uk_faq_config_tenant），不按应用多行：ERP 只有一个内置助手，
--    多行会让"当前生效的是哪一行"变成需要解释的问题。
-- 2. app_secret 只存密文（AES-GCM，密钥来自 LITEERP_FAQ_SECRET_KEY），
--    接口只回掩码；轮换密钥时整列覆盖，不做历史版本——旧密钥在平台侧 rotate 后即失效，
--    本地留旧密文没有意义。
-- 3. 缓存 TTL、限流、话术开关、降级话术都随配置走：这些是"降低不必要远程调用"的
--    调节旋钮，运维要能在后台按平台额度调整，不该重新发版。
-- 4. 本地话术单独一表，运营自己维护常见问题；命中即本地作答，不发远程请求。
--    内置话术在代码里（FaqLocalPhrase），本表只放租户自定义部分。
-- ============================================================

create table sys_faq_config (
    id                    bigint      not null primary key,
    tenant_id             bigint      not null,
    enabled               tinyint     default 0,
    base_url              varchar(255),
    app_id                varchar(64),
    app_secret_cipher     varchar(512),
    title                 varchar(64),
    greeting              varchar(255),
    timeout_ms            int         default 8000,
    max_attempts          int         default 2,
    cache_ttl_seconds     int         default 600,
    rate_limit_per_minute int         default 20,
    local_phrase_enabled  tinyint     default 1,
    degrade_reply         varchar(500),
    last_test_at          datetime,
    last_test_ok          tinyint,
    last_test_message     varchar(255),
    created_at            datetime,
    updated_at            datetime,
    created_by            bigint,
    updated_by            bigint,
    deleted               tinyint     default 0
);
create unique index uk_faq_config_tenant on sys_faq_config (tenant_id);

create table sys_faq_phrase (
    id         bigint        not null primary key,
    tenant_id  bigint        not null,
    title      varchar(64)   not null,
    keywords   varchar(255)  not null,
    answer     varchar(1000) not null,
    sort_no    int           default 0,
    enabled    tinyint       default 1,
    created_at datetime,
    updated_at datetime,
    created_by bigint,
    updated_by bigint,
    deleted    tinyint       default 0
);
create index idx_faq_phrase_tenant on sys_faq_phrase (tenant_id, enabled);