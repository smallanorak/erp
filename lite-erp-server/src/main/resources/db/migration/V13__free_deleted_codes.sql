-- v1.5.1：把历史"逻辑删除"占用的编码释放出来
--
-- 背景：主数据删除走逻辑删除（deleted=1），但唯一索引 (tenant_id, code) 不看 deleted，
-- 于是删掉的记录仍然占着编码：用户想用同一个编码重建会被回"编码已存在"，列表里却看不到。
-- 应用侧已在 deleteData 里改成"删除时把编码改为 code#id"，这里把升级前遗留的老数据补齐，
-- 否则老库升级后依然踩同一个坑。
--
-- 只处理尚未带 '#' 的历史行；重复执行无副作用。
update md_material set code = concat(substring(code, 1, 40), '#', id) where deleted = 1 and code not like '%#%';
update md_customer set code = concat(substring(code, 1, 40), '#', id) where deleted = 1 and code not like '%#%';
update md_supplier set code = concat(substring(code, 1, 40), '#', id) where deleted = 1 and code not like '%#%';
update md_warehouse set code = concat(substring(code, 1, 40), '#', id) where deleted = 1 and code not like '%#%';
update md_unit set code = concat(substring(code, 1, 20), '#', id) where deleted = 1 and code not like '%#%';