-- 初始化：用户 / 角色 / 权限 / 审计
-- 说明：所有业务表统一带 deleted 逻辑删除标记，唯一约束使用部分索引以兼容逻辑删除。

create table sys_user
(
    id              bigserial primary key,
    username        varchar(64)  not null,
    password        varchar(100) not null,
    nickname        varchar(64),
    email           varchar(128),
    phone           varchar(32),
    status          smallint     not null default 0, -- 0 正常 1 停用
    failed_attempts smallint     not null default 0,
    locked_until    timestamptz,
    mfa_enabled     boolean      not null default false,
    mfa_secret      varchar(255),
    mfa_last_window bigint,
    last_login_at   timestamptz,
    created_at      timestamptz  not null default now(),
    updated_at      timestamptz  not null default now(),
    deleted         smallint     not null default 0
);

create unique index uk_sys_user_username on sys_user (username) where deleted = 0;

create table sys_role
(
    id         bigserial primary key,
    code       varchar(64) not null,
    name       varchar(64) not null,
    remark     varchar(255),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    deleted    smallint    not null default 0
);

create unique index uk_sys_role_code on sys_role (code) where deleted = 0;

create table sys_user_role
(
    user_id bigint not null references sys_user (id) on delete cascade,
    role_id bigint not null references sys_role (id) on delete cascade,
    primary key (user_id, role_id)
);

create table sys_permission
(
    id         bigserial primary key,
    code       varchar(128) not null,
    name       varchar(128) not null,
    type       varchar(32)  not null default 'API',
    created_at timestamptz  not null default now()
);

create unique index uk_sys_permission_code on sys_permission (code);

create table sys_role_permission
(
    role_id       bigint not null references sys_role (id) on delete cascade,
    permission_id bigint not null references sys_permission (id) on delete cascade,
    primary key (role_id, permission_id)
);

create table sys_audit_log
(
    id          bigserial primary key,
    event_type  varchar(64) not null,
    actor_id    bigint,
    actor_name  varchar(64),
    target_type varchar(64),
    target_id   varchar(64),
    ip          varchar(64),
    user_agent  varchar(256),
    result      varchar(16) not null,
    detail      text,
    created_at  timestamptz not null default now()
);

create index idx_sys_audit_log_created_at on sys_audit_log (created_at desc);
create index idx_sys_audit_log_actor on sys_audit_log (actor_id);

insert into sys_role (code, name, remark)
values ('ADMIN', '系统管理员', '内置角色，拥有全部权限'),
       ('USER', '普通用户', '内置角色，只读权限');

insert into sys_permission (code, name, type)
values ('system:user:list', '用户-查询', 'API'),
       ('system:user:create', '用户-新增', 'API'),
       ('system:user:update', '用户-修改', 'API'),
       ('system:user:delete', '用户-删除', 'API'),
       ('system:role:list', '角色-查询', 'API'),
       ('system:role:create', '角色-新增', 'API'),
       ('system:role:update', '角色-修改', 'API'),
       ('system:role:delete', '角色-删除', 'API');

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN';

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         join sys_permission p on p.code in ('system:user:list', 'system:role:list')
where r.code = 'USER';
