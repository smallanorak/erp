-- ============================================================
-- 审批超时提醒（V21）
--
-- 待办压在某个人手上三天，之前系统完全无感：申请人只能打电话问，
-- 管理员也看不出"哪条卡住了"。这一版只做"能从界面上看出来 + 定时记一次提醒"，
-- 不做消息推送——通知渠道（企业微信/飞书/邮件）因租户而异，先留字段，接渠道时不用改表。
--
-- remind_count   已经提醒过几次，界面上显示"已提醒 N 次"，也用于限流避免每小时刷一遍
-- last_remind_at 上一次提醒时间，配合提醒间隔使用
-- ============================================================

alter table wf_task add column remind_count int not null default 0;
alter table wf_task add column last_remind_at datetime;

-- 超时扫描按"状态 + 创建时间"走，任务表会随单据量线性增长，这个索引省的是整表扫
create index idx_wf_task_overdue on wf_task (tenant_id, status, created_at);