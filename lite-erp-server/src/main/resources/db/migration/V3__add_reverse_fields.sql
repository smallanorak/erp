-- V3：红冲相关字段
-- 说明：红冲不新建单据，而是在原单上打标记（状态 REVERSED + 红冲时间 + 原因），
--       并生成反向库存流水。这样"冲了什么、什么时候冲的、为什么冲"三件事都能查到。
-- 兼容性：add column 语法在 MySQL 8 与 H2(MySQL 模式) 下一致，列上不写 COMMENT 以规避方言差异。
-- 注：fin_ar_ap(tenant_id, source_type, source_id) 的索引已在 V1 中建立（idx_arap_source），此处不重复创建。

alter table pur_receipt add column reversed_at datetime;
alter table pur_receipt add column reverse_reason varchar(255);

alter table sal_shipment add column reversed_at datetime;
alter table sal_shipment add column reverse_reason varchar(255);