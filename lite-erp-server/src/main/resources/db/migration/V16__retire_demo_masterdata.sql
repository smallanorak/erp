-- ============================================================
-- 退掉 V2 直接写进 1 号账套的"演示主数据"
--
-- 样例数据现在只有一处来源：首启向导里的「导入样例数据」
-- （3 个客户、5 个物料、2 张单据，见 SampleDataService）。
-- 两套并存会让新库一打开就有 10 个物料、6 个客户，报表数字也分成两半。
--
-- 清理条件很保守：只在"这套主数据确实没被用过"时删——
-- 账套里只要有过任何业务单据、库存流水或往来账，就整段跳过，
-- 老库升级过来不会掉数据。
-- 删除范围也只认 V2 写死的 ID，用户自己建的主数据不碰。
-- ============================================================

delete from md_material
where tenant_id = 1
  and id in (3001, 3002, 3003, 3004, 3005)
  and not exists (select 1 from pur_order where tenant_id = 1)
  and not exists (select 1 from sal_order where tenant_id = 1)
  and not exists (select 1 from inv_txn where tenant_id = 1)
  and not exists (select 1 from inv_stock where tenant_id = 1)
  and not exists (select 1 from fin_ar_ap where tenant_id = 1);

delete from md_customer
where tenant_id = 1
  and id in (4001, 4002, 4003)
  and not exists (select 1 from pur_order where tenant_id = 1)
  and not exists (select 1 from sal_order where tenant_id = 1)
  and not exists (select 1 from inv_txn where tenant_id = 1)
  and not exists (select 1 from inv_stock where tenant_id = 1)
  and not exists (select 1 from fin_ar_ap where tenant_id = 1);

delete from md_supplier
where tenant_id = 1
  and id in (5001, 5002)
  and not exists (select 1 from pur_order where tenant_id = 1)
  and not exists (select 1 from sal_order where tenant_id = 1)
  and not exists (select 1 from inv_txn where tenant_id = 1)
  and not exists (select 1 from inv_stock where tenant_id = 1)
  and not exists (select 1 from fin_ar_ap where tenant_id = 1);

-- 仓库和单位还要额外确认没人引用：物料或单据指过来的话，删了就成了悬空外键
delete from md_warehouse
where tenant_id = 1
  and id in (2001, 2002)
  and not exists (select 1 from md_material where tenant_id = 1)
  and not exists (select 1 from pur_order where tenant_id = 1)
  and not exists (select 1 from sal_order where tenant_id = 1)
  and not exists (select 1 from inv_txn where tenant_id = 1)
  and not exists (select 1 from inv_stock where tenant_id = 1);

delete from md_unit
where tenant_id = 1
  and id in (1001, 1002, 1003, 1004, 1005)
  and not exists (select 1 from md_material where tenant_id = 1)
  and not exists (select 1 from pur_order where tenant_id = 1)
  and not exists (select 1 from sal_order where tenant_id = 1);