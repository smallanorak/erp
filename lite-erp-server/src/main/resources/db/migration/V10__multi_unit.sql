-- V10：多单位换算（副单位 + 换算率）
--
-- 背景：钢材按吨买、按公斤卖；化工按桶进、按升出。只给一个单位，这类客户在
-- 第一天就卡住。但库存与成本必须只有一个口径，否则账永远对不上。
--
-- 设计（见 ADR-021）：
--   * md_material.unit_* 仍然是「库存主单位」，inv_stock / inv_txn 全部用它计量，语义不变
--   * 新增 aux_unit_* 副单位 + aux_rate：1 副单位 = aux_rate 主单位（如 1 吨 = 1000 公斤）
--   * 单据行新增 input_unit / input_qty / input_rate：
--       录入时按录入单位填数量单价，落库的 qty/price 一律折算成主单位
--       录入信息保留，是为了打印时能显示"2 吨"，而不是让客户自己去算 2000 公斤

alter table md_material add column aux_unit_id bigint;
alter table md_material add column aux_unit_name varchar(32);
alter table md_material add column aux_rate decimal(18,6) default 1;

alter table pur_order_item add column input_unit varchar(32);
alter table pur_order_item add column input_qty decimal(18,4);
alter table pur_order_item add column input_rate decimal(18,6) default 1;

alter table pur_receipt_item add column input_unit varchar(32);
alter table pur_receipt_item add column input_qty decimal(18,4);
alter table pur_receipt_item add column input_rate decimal(18,6) default 1;

alter table sal_order_item add column input_unit varchar(32);
alter table sal_order_item add column input_qty decimal(18,4);
alter table sal_order_item add column input_rate decimal(18,6) default 1;

alter table sal_shipment_item add column input_unit varchar(32);
alter table sal_shipment_item add column input_qty decimal(18,4);
alter table sal_shipment_item add column input_rate decimal(18,6) default 1;