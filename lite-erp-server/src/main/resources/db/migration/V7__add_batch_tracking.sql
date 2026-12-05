-- ============================================================
-- 批次号追踪
--
-- 设计取舍：不新建「批次余额表」。
-- 批次余量由 inv_txn 按 (仓库, 物料, 批次号) 聚合得出，因此不存在
-- 「批次账与库存账对不上」这种双写事故——库存只有一个真相（inv_stock），
-- 批次是流水的维度，不是第二份余额。
--
-- 代价是批次余量查询要走聚合。中小企业单账套流水几十万行量级，
-- 加好索引完全够用；真到千万级再上物化表，那时也知道该按什么维度物化了。
--
-- 成本口径不变：仍按物料的移动加权平均计价，批次只解决「追溯」，
-- 不做批次级个别计价（那是另一个量级的功能，且有明确会计前提）。
-- ============================================================

alter table md_material add column batch_managed tinyint default 0;

alter table inv_txn add column batch_no varchar(64);
alter table pur_receipt_item add column batch_no varchar(64);
alter table sal_shipment_item add column batch_no varchar(64);
alter table inv_adjustment_item add column batch_no varchar(64);

create index idx_txn_batch on inv_txn (tenant_id, material_id, batch_no);
create index idx_txn_batch_wh on inv_txn (tenant_id, warehouse_id, material_id, batch_no);