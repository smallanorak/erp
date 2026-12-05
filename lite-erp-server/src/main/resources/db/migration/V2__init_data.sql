-- ============================================================
-- 演示主数据：默认租户 1（LiteERP 演示账套）
-- 账号与角色由 AdminInitializer 在启动时创建（密码用 BCrypt 实时生成）
-- ============================================================

insert into md_unit (id, tenant_id, code, name, status, created_at, updated_at, deleted) values
(1001, 1, 'PCS', '个', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(1002, 1, 'SET', '台', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(1003, 1, 'BOX', '箱', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(1004, 1, 'KG', '千克', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(1005, 1, 'M', '米', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);

insert into md_warehouse (id, tenant_id, code, name, address, manager, phone, status, created_at, updated_at, deleted) values
(2001, 1, 'WH01', '主仓', '厂区一号库', '张仓管', '13800000001', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(2002, 1, 'WH02', '备件仓', '厂区二号库', '李仓管', '13800000002', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);

insert into md_material (id, tenant_id, code, name, spec, category, unit_id, unit_name, barcode, purchase_price, sale_price, safety_stock, status, created_at, updated_at, deleted) values
(3001, 1, 'M-1001', '不锈钢法兰', 'DN50 PN16', '五金件', 1001, '个', '6900000000011', 12.50, 19.90, 100, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(3002, 1, 'M-1002', '工业轴承', '6204-2RS', '标准件', 1001, '个', '6900000000028', 8.00, 13.50, 200, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(3003, 1, 'M-1003', '液压油管', '内径12mm', '耗材', 1005, '米', '6900000000035', 6.20, 11.00, 300, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(3004, 1, 'M-1004', '伺服电机', '750W 220V', '电气件', 1002, '台', '6900000000042', 860.00, 1350.00, 5, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(3005, 1, 'M-1005', '包装纸箱', '400x300x250', '包装', 1003, '箱', '6900000000059', 3.80, 7.50, 50, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);

insert into md_customer (id, tenant_id, code, name, contact, phone, address, credit_limit, status, created_at, updated_at, deleted) values
(4001, 1, 'C-001', '青岛海联机械有限公司', '王经理', '13900000001', '青岛市城阳区工业园', 200000.00, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(4002, 1, 'C-002', '潍坊恒达设备厂', '刘总', '13900000002', '潍坊市奎文区', 100000.00, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(4003, 1, 'C-003', '烟台众诚五金商行', '陈老板', '13900000003', '烟台市芝罘区', 50000.00, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);

insert into md_supplier (id, tenant_id, code, name, contact, phone, address, bank_name, bank_account, status, created_at, updated_at, deleted) values
(5001, 1, 'S-001', '宁波精工标准件有限公司', '周经理', '13700000001', '宁波市北仑区', '中国银行北仑支行', '6222000011112222', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(5002, 1, 'S-002', '深圳汇川电气代理商', '吴经理', '13700000002', '深圳市宝安区', '招商银行宝安支行', '6225000033334444', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);