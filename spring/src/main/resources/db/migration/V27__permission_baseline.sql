-- V27：企业权限基线——角色数据范围、部门多级、资源树与强制改密
--
-- 对应 docs/permission-design.md 7.1。只加列/加表/加约束，不改既有数据；
-- 回填只针对内置角色与现有部门树。

-- ---------------------------------------------------------------------------
-- 1. sys_user：强制改密、邮箱/手机唯一、状态 CHECK
-- ---------------------------------------------------------------------------
alter table sys_user add column must_change_password boolean not null default false;
comment on column sys_user.must_change_password is '管理员重置密码后置 true，首次登录必须改密';

-- 历史重复数据必须先人工合并；索引创建失败时不要跳过，按 permission-design 7.4 处理
create unique index uq_sys_user_email
    on sys_user (lower(email)) where is_deleted = false and email is not null;

create unique index uq_sys_user_phone
    on sys_user (phone) where is_deleted = false and phone is not null;

alter table sys_user add constraint ck_sys_user_status check (status in (0, 1));

-- ---------------------------------------------------------------------------
-- 2. sys_role：排序、内置标识、数据范围
-- ---------------------------------------------------------------------------
alter table sys_role add column sort integer not null default 0;
alter table sys_role add column built_in boolean not null default false;
alter table sys_role add column data_scope varchar(16) not null default 'SELF';

alter table sys_role add constraint ck_sys_role_data_scope check (
    data_scope in ('ALL', 'DEPT', 'DEPT_AND_CHILD', 'SELF', 'CUSTOM'));

comment on column sys_role.built_in is '内置角色：不可删除、不可改 code、不可停用';
comment on column sys_role.data_scope is '数据范围：ALL / DEPT / DEPT_AND_CHILD / SELF / CUSTOM';

update sys_role set built_in = true, data_scope = 'ALL' where code = 'ADMIN';
update sys_role set data_scope = 'DEPT_AND_CHILD' where code = 'MANAGER';
update sys_role set data_scope = 'ALL' where code = 'FINANCE';
update sys_role set data_scope = 'SELF' where code = 'STAFF';

-- ---------------------------------------------------------------------------
-- 3. sys_dept：祖先路径、层级、联系方式（最多五级）
-- ---------------------------------------------------------------------------
alter table sys_dept add column ancestors varchar(500) not null default '0';
alter table sys_dept add column level smallint not null default 1;
alter table sys_dept add column phone varchar(32);
alter table sys_dept add column email varchar(128);

alter table sys_dept add constraint ck_sys_dept_level check (level between 1 and 5);

comment on column sys_dept.ancestors is '祖先路径，根部门为 0，形如 0,1,5';
comment on column sys_dept.level is '层级，根部门为 1，最多 5 级';

-- 按现有 parent_id 回填路径与层级（根部门 ancestors = '0'，子部门 = 父.ancestors || 父.id）
with recursive tree as (
    select id, parent_id, '0'::varchar as ancestors, 1::smallint as level
    from sys_dept
    where parent_id is null
      and is_deleted = false
    union all
    select d.id,
           d.parent_id,
           (t.ancestors || ',' || d.parent_id)::varchar as ancestors,
           (t.level + 1)::smallint as level
    from sys_dept d
             join tree t on d.parent_id = t.id
    where d.is_deleted = false
)
update sys_dept
set ancestors = tree.ancestors,
    level     = tree.level
from tree
where sys_dept.id = tree.id;

-- ---------------------------------------------------------------------------
-- 4. sys_permission：资源树字段，code 改为可空
-- ---------------------------------------------------------------------------
alter table sys_permission add column parent_id bigint references sys_permission (id);
alter table sys_permission add column route_path varchar(255);
alter table sys_permission add column component varchar(255);
alter table sys_permission add column icon varchar(64);
alter table sys_permission add column visible boolean not null default true;
alter table sys_permission add column status smallint not null default 0;

alter table sys_permission alter column code drop not null;

-- 旧的全量唯一索引不再适用（DIR/MENU 的 code 为空），改为部分唯一索引
drop index if exists uq_sys_permission_code;
drop index if exists uk_sys_permission_code;
create unique index uq_sys_permission_code
    on sys_permission (code) where code is not null and is_deleted = false;

alter table sys_permission add constraint ck_sys_permission_type check (
    type in ('DIR', 'MENU', 'BUTTON', 'API'));
alter table sys_permission add constraint ck_sys_permission_status check (status in (0, 1));
alter table sys_permission add constraint ck_sys_permission_code_scope check (
    (type in ('DIR', 'MENU') and code is null)
    or (type in ('BUTTON', 'API') and code is not null));

comment on column sys_permission.parent_id is '父资源；DIR → MENU → MENU → BUTTON/API';
comment on column sys_permission.route_path is 'MENU 前端路由，以 / 开头';
comment on column sys_permission.component is 'MENU 前端组件路径';
comment on column sys_permission.visible is '菜单是否可见';
comment on column sys_permission.status is '0 启用 / 1 停用';

-- ---------------------------------------------------------------------------
-- 5. sys_role_dept：CUSTOM 数据范围的部门集合
-- ---------------------------------------------------------------------------
create table sys_role_dept
(
    role_id      bigint      not null references sys_role (id) on delete cascade,
    dept_id      bigint      not null references sys_dept (id) on delete cascade,
    created_time timestamptz not null default now(),
    created_id   bigint,
    primary key (role_id, dept_id)
);

comment on table sys_role_dept is '角色自定义数据范围的部门集合，仅 data_scope = CUSTOM 时使用';
