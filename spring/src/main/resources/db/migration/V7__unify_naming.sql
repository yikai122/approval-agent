-- 命名统一：部门、关联表、外键与索引
-- 对齐 docs/external/dbdd.md 第 2.3 节

-- 1. 去掉 V1 遗留的重复唯一索引（V3 已重建为 uq_sys_permission_code）
drop index if exists uk_sys_permission_code;

-- 2. 部门统一为 dept
alter table sys_department rename to sys_dept;
alter table sys_user rename column department_id to dept_id;
alter table approval_request rename column department_id to dept_id;

alter index ix_sys_user_department rename to ix_sys_user_dept;
alter index uq_sys_department_code rename to uq_sys_dept_code;
alter index uq_sys_department_uuid rename to uq_sys_dept_uuid;

-- 3. 关联表统一复数
alter table sys_user_role rename to sys_user_roles;
alter table sys_role_permission rename to sys_role_permissions;

-- 4. 外键约束统一 fk_ 前缀
alter table sys_user_roles rename constraint sys_user_role_user_id_fkey
    to fk_sys_user_roles_user_id;
alter table sys_user_roles rename constraint sys_user_role_role_id_fkey
    to fk_sys_user_roles_role_id;
alter table sys_role_permissions rename constraint sys_role_permission_role_id_fkey
    to fk_sys_role_permissions_role_id;
alter table sys_role_permissions rename constraint sys_role_permission_permission_id_fkey
    to fk_sys_role_permissions_permission_id;
alter table sys_user rename constraint sys_user_department_id_fkey
    to fk_sys_user_dept_id;
alter table approval_request rename constraint approval_request_department_id_fkey
    to fk_approval_request_dept_id;
alter table approval_request rename constraint approval_request_current_approver_id_fkey
    to fk_approval_request_current_approver_id;
alter table sys_dept rename constraint sys_department_manager_id_fkey
    to fk_sys_dept_manager_id;
