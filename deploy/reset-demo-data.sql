-- ============================================================================
-- 开发 / 演示环境重置
--
-- 用途：把库清到干净状态，让 Flyway 从 V1 重新执行，重建角色、权限、部门、
--       节点库与两条内置流程。
--
-- 警告：
--   1. 仅限开发与演示库；生产库禁止执行。
--   2. 执行前必须备份。
--   3. 执行后必须重启 approval-server，否则 Flyway 不会重跑。
--   4. 连接角色需是 schema 属主（通常是 approval_owner）。
--
-- 为什么不能只 TRUNCATE：角色、权限、部门、节点、流程都是 Flyway 迁移里的种子，
-- 迁移只执行一次；只删数据不会让种子回来。必须连 flyway_schema_history 一起清掉。
-- ============================================================================

-- 0) 备份（在能访问数据库的机器上执行，示例）
-- pg_dump -h 127.0.0.1 -p 5432 -U approval_owner -Fc approval_dev \
--   > "approval_dev_$(date +%Y%m%d_%H%M).dump"

-- 1) 重建 schema（flyway_schema_history 随之清除）
drop schema public cascade;
create schema public;

-- 2) 重启后端，等待 Flyway 重跑 V1–V23
-- systemctl restart approval-server
-- 或本地：cd spring && mvn spring-boot:run "-Dspring-boot.run.profiles=dev"

-- 3) 重启后验证（逐条执行，结果应与注释一致）
-- 权限码：原有 17 个 + V20 节点管理 4 个 = 21
-- select count(*) from sys_permission;

-- 角色：ADMIN / MANAGER / FINANCE / STAFF（USER 已被 V22 合并删除）
-- select code, name from sys_role order by id;

-- 部门：6 个；HQ 的 parent_id 为空，其余挂在 HQ 下
-- select code, name, parent_id from sys_dept order by "order";

-- 节点库：3 个
-- select code, executor_type from workflow_node order by id;

-- 办理人规则：部门主管（DEPT）、财务（ROLE）、管理员（ROLE）
-- select n.code, p.rule_type, p.dept_scope, p.source_id
--   from workflow_node n join workflow_node_participant p on p.node_id = n.id
--  order by n.id, p.priority;

-- 流程：2 条，节点均为 NODE（SUBMIT/END 的 node_id 为空）
-- select k.code, p.version_no, p.status from workflow_package k
--   join workflow_process p on p.flow_id = k.id;
-- select a.node_code, a.node_type, a.node_id from workflow_activity a
--   join workflow_process p on p.id = a.flow_version_id
--  where p.status = 'PUBLISHED' order by a."order";

-- 用户：只有启动器创建的 admin
-- select username, nickname from sys_user;

-- 4) 恢复可用状态的最小操作（演示前）
--    a. 用 admin 登录，创建部门主管用户并设置部门 manager_id
--    b. 创建至少一个 FINANCE 角色用户
--    c. 否则提交单据会按 fail-fast 报「未解析到可用审批人」
