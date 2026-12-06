-- ============================================================
-- 审批快照与索引（V20）
--
-- 1. wf_instance.snapshot_nodes：提交时把节点定义存一份。
--    流程配置是"整条流程节点整体替换"的保存方式，没有快照时，
--    改版会把历史单据的节点名、层级一起改写。
-- 2. 补 (tenant_id, def_id, status) 索引：改流程前要查在途实例，
--    目前只能扫 biz_type 索引。
-- ============================================================

alter table wf_instance add column snapshot_nodes text;

create index idx_wf_inst_def on wf_instance (tenant_id, def_id, status);