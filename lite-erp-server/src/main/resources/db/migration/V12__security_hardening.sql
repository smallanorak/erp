-- v1.5.1 安全加固
-- 首次登录强制改密标记：初始管理员使用默认/随机口令时置 1，改密后由应用置回 0。
-- 老库升级后默认 0，已有账号不会被突兀地打断。
alter table sys_user add column must_change_pwd tinyint not null default 0;