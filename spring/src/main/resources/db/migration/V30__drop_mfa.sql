-- V30：范围调整——MFA（TOTP）移出范围
--
-- 决策：本项目定位为审批工作流演示，认证保持用户名 + 密码 + 会话 + 限流/锁定，
-- 不再提供 TOTP 双因素认证。V28 建的表与 sys_user 的三列在此移除；
-- V29 种下的 system:user:reset-mfa 权限码一并清理。
--
-- 只删本项目自建的 MFA 结构，不影响其它列与数据。

drop table if exists sys_user_mfa_recovery_code;

alter table sys_user drop column if exists mfa_enabled;
alter table sys_user drop column if exists mfa_secret;
alter table sys_user drop column if exists mfa_last_window;

delete from sys_role_permission
where permission_id in (select id from sys_permission where code = 'system:user:reset-mfa');

delete from sys_permission where code = 'system:user:reset-mfa';
