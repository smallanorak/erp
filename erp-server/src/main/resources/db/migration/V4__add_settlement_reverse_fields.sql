-- V4: 收付款单支持反核销
-- 与 V3 给采购入库/销售出库红冲加审计字段的思路一致：
-- 反核销不删单据，而是在原单上留痕，账要能复盘。
alter table fin_settlement add column reversed_at datetime;
alter table fin_settlement add column reverse_reason varchar(255);