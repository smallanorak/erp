-- V9：入库单支持录入生产日期 / 到期日
--
-- 背景：原先效期只能靠 md_material.shelf_life_days 从"验收当天"往前推，
-- 但现实是同一批货的生产日期往往比到货早几天到几周，食品、化工、医药尤其明显。
-- 不给仓管录生产日期的口子，算出来的到期日就会偏晚，临期预警就失去意义。

alter table pur_receipt_item add column production_date date;
alter table pur_receipt_item add column expiry_date date;