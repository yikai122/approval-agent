-- V40 清理已移出范围的认证能力：密码历史、强制改密
drop table if exists sys_password_history;
alter table sys_user drop column if exists must_change_password;
