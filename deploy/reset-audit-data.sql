-- 审计/登录日志全量清空重建脚本（仅 dev/测试/排障，不用于生产保留策略）
--
-- 背景：sys_audit_log / sys_login_log 只追加，approval_app 已撤销 UPDATE/DELETE，
--       应用账号无法清理。需要重置测试数据时，由 owner/DBA 执行本脚本。
-- 用法（示例）：
--   psql -h 127.0.0.1 -U approval_owner -d approval_dev -f deploy/reset-audit-data.sql
--
-- 注意：会清空历史，不可恢复；生产不要执行。

truncate table sys_audit_log restart identity;
truncate table sys_login_log restart identity;
