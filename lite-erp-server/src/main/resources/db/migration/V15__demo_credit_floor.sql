-- ============================================================
-- 演示数据补两位数：让新装的人一进销售订单就能看见闸门
--
-- 空值语义是"不限"（老数据行为不变），但如果演示库里所有物料都没限价、
-- 所有客户都没授信，用户就永远看不到这个功能在工作。
-- 这里只给"还没设过"的演示数据补默认值：
--   物料最低售价 = 参考售价 × 80%
--   客户授信额度 = 50000
-- 已有值的一律不动。
-- ============================================================

update md_material
set min_price = round(sale_price * 0.8, 4)
where tenant_id = 1 and (min_price is null or min_price = 0) and sale_price > 0;

update md_customer
set credit_limit = 50000
where tenant_id = 1 and (credit_limit is null or credit_limit = 0);