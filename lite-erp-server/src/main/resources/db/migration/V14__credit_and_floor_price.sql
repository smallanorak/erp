-- ============================================================
-- v1.7.0：老板能用的两把闸门
--
-- 1. 物料最低售价（min_price）：低于这个价卖出去，等于把利润送人。
--    字段放在物料上而不是"价格策略表"里，是因为中小企业就一个价：
--    「这个货低于 800 别卖」，他脑子里不会去维护一张策略矩阵。
--    0 表示不限价，保持既有物料的默认行为。
--
-- 2. 两个放行权限码：
--    sal:price-override  低于最低售价放行
--    sal:credit-override 超信用额度放行
--    这两个动作本质是"替老板签字兜底"，所以默认只授给管理员，
--    销售员越线必须找人放行，而不是自己改个价就完事。
-- ============================================================

alter table md_material add column min_price decimal(18,4) default 0;

insert into sys_permission (id, tenant_id, code, name, module, type, sort_no, created_at, updated_at, deleted) values
(9033, 1, 'sal:price-override',  '低于最低售价放行', '销售', 'ACTION', 357, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(9034, 1, 'sal:credit-override', '超信用额度放行',   '销售', 'ACTION', 358, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);