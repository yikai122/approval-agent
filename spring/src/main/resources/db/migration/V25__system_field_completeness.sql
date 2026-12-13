-- V25：system 模块字段补全（通用企业后台基线，不做多租户）
--
-- 1. 用户补工号、头像、最后登录 IP、密码最后修改时间、备注；
-- 2. 角色、部门补启停状态（docs/db-design.md 5.5 已列为缺口）；
-- 3. 权限补模块、说明、排序（仍是 API 权限，不引入菜单树）；
-- 4. 两张关联表补授权时间与操作人，回答“谁在何时授予”。
--
-- 只加列、加索引，不改既有列，不动数据。

-- ---------------------------------------------------------------------------
-- 1. sys_user
-- ---------------------------------------------------------------------------
alter table sys_user add column employee_no varchar(64);
alter table sys_user add column avatar varchar(512);
alter table sys_user add column last_login_ip varchar(64);
alter table sys_user add column password_updated_time timestamptz;
alter table sys_user add column description varchar(255);

-- 工号在软删除范围内唯一；允许为空（历史账号无工号）
create unique index uq_sys_user_employee_no
    on sys_user (employee_no) where is_deleted = false and employee_no is not null;

comment on column sys_user.employee_no is '工号；软删除范围内唯一，可为空';
comment on column sys_user.avatar is '头像地址，可为空';
comment on column sys_user.last_login_ip is '最近一次登录 IP，登录成功时回写';
comment on column sys_user.password_updated_time is '密码最后修改时间，用于合规审计与会话失效判断';
comment on column sys_user.description is '备注';

-- ---------------------------------------------------------------------------
-- 2. sys_role / sys_dept 启停
-- ---------------------------------------------------------------------------
alter table sys_role add column status smallint not null default 0;
alter table sys_role add constraint ck_sys_role_status check (status in (0, 1));
comment on column sys_role.status is '0 启用 / 1 停用；停用角色不再授予任何权限，但保留关联';

alter table sys_dept add column status smallint not null default 0;
alter table sys_dept add constraint ck_sys_dept_status check (status in (0, 1));
comment on column sys_dept.status is '0 启用 / 1 停用；停用部门不再接收新单据与待办';

-- ---------------------------------------------------------------------------
-- 3. sys_permission 分组信息
-- ---------------------------------------------------------------------------
alter table sys_permission add column module varchar(64);
alter table sys_permission add column description varchar(255);
alter table sys_permission add column sort integer not null default 0;

create index ix_sys_permission_module
    on sys_permission (module, sort) where is_deleted = false;

comment on column sys_permission.module is '权限所属模块，如 用户管理 / 流程定义';
comment on column sys_permission.sort is '同模块内展示顺序';

-- ---------------------------------------------------------------------------
-- 4. 关联表授权痕迹
-- ---------------------------------------------------------------------------
alter table sys_user_role add column created_time timestamptz not null default now();
alter table sys_user_role add column created_id bigint;

alter table sys_role_permission add column created_time timestamptz not null default now();
alter table sys_role_permission add column created_id bigint;

comment on column sys_user_role.created_time is '授予时间，用于授权追溯';
comment on column sys_role_permission.created_time is '授予时间，用于授权追溯';
