-- V26：system 模块三组基础表——数据字典、参数配置、岗位
--
-- 1. sys_dict_type / sys_dict_data：枚举值集中管理，避免前端硬编码；
-- 2. sys_config：运行期可改的系统参数；
-- 3. sys_post / sys_user_post：岗位与用户-岗位关联。
--
-- 表结构遵循 docs/db-design.md 2.1/2.2：单数表名、id + uuid、软删除三字段、
-- created_time/updated_time 默认 now()、唯一索引带 where is_deleted = false。

-- ---------------------------------------------------------------------------
-- 1. 字典类型
-- ---------------------------------------------------------------------------
create table sys_dict_type
(
    id           bigserial primary key,
    uuid         varchar(36)  not null default gen_random_uuid()::text,
    dict_type    varchar(100) not null,
    name         varchar(100) not null,
    status       smallint     not null default 0,
    description  varchar(255),
    created_time timestamptz  not null default now(),
    updated_time timestamptz  not null default now(),
    deleted_time timestamptz,
    is_deleted   boolean      not null default false,
    created_id   bigint,
    updated_id   bigint,
    deleted_id   bigint
);

create unique index uq_sys_dict_type_uuid on sys_dict_type (uuid);
create unique index uq_sys_dict_type_code on sys_dict_type (dict_type) where is_deleted = false;
create index ix_sys_dict_type_status on sys_dict_type (status) where is_deleted = false;

alter table sys_dict_type
    add constraint ck_sys_dict_type_status check (status in (0, 1));
comment on table sys_dict_type is '字典类型；dict_type 是业务使用的唯一编码';
comment on column sys_dict_type.status is '0 启用 / 1 停用';

-- ---------------------------------------------------------------------------
-- 2. 字典数据
-- ---------------------------------------------------------------------------
create table sys_dict_data
(
    id           bigserial primary key,
    uuid         varchar(36)  not null default gen_random_uuid()::text,
    type_id      bigint       not null references sys_dict_type (id) on delete cascade,
    label        varchar(100) not null,
    dict_value   varchar(100) not null,
    sort         integer      not null default 0,
    status       smallint     not null default 0,
    description  varchar(255),
    created_time timestamptz  not null default now(),
    updated_time timestamptz  not null default now(),
    deleted_time timestamptz,
    is_deleted   boolean      not null default false,
    created_id   bigint,
    updated_id   bigint,
    deleted_id   bigint
);

create unique index uq_sys_dict_data_uuid on sys_dict_data (uuid);
create unique index uq_sys_dict_data_value on sys_dict_data (type_id, dict_value) where is_deleted = false;
create index ix_sys_dict_data_type_sort on sys_dict_data (type_id, sort) where is_deleted = false;

alter table sys_dict_data
    add constraint ck_sys_dict_data_status check (status in (0, 1));
comment on table sys_dict_data is '字典数据；同一类型下 value 唯一';

-- ---------------------------------------------------------------------------
-- 3. 参数配置
-- ---------------------------------------------------------------------------
create table sys_config
(
    id           bigserial primary key,
    uuid         varchar(36)  not null default gen_random_uuid()::text,
    config_key   varchar(128) not null,
    config_value text,
    name         varchar(128) not null,
    status       smallint     not null default 0,
    description  varchar(255),
    created_time timestamptz  not null default now(),
    updated_time timestamptz  not null default now(),
    deleted_time timestamptz,
    is_deleted   boolean      not null default false,
    created_id   bigint,
    updated_id   bigint,
    deleted_id   bigint
);

create unique index uq_sys_config_uuid on sys_config (uuid);
create unique index uq_sys_config_key on sys_config (config_key) where is_deleted = false;

alter table sys_config
    add constraint ck_sys_config_status check (status in (0, 1));
comment on table sys_config is '系统参数；config_key 全局唯一';

-- ---------------------------------------------------------------------------
-- 4. 岗位
-- ---------------------------------------------------------------------------
create table sys_post
(
    id           bigserial primary key,
    uuid         varchar(36) not null default gen_random_uuid()::text,
    code         varchar(64) not null,
    name         varchar(64) not null,
    sort         integer     not null default 0,
    status       smallint    not null default 0,
    description  varchar(255),
    created_time timestamptz not null default now(),
    updated_time timestamptz not null default now(),
    deleted_time timestamptz,
    is_deleted   boolean     not null default false,
    created_id   bigint,
    updated_id   bigint,
    deleted_id   bigint
);

create unique index uq_sys_post_uuid on sys_post (uuid);
create unique index uq_sys_post_code on sys_post (code) where is_deleted = false;
create index ix_sys_post_status_sort on sys_post (status, sort) where is_deleted = false;

alter table sys_post
    add constraint ck_sys_post_status check (status in (0, 1));
comment on table sys_post is '岗位；与部门正交，用户可多岗';

-- ---------------------------------------------------------------------------
-- 5. 用户-岗位
-- ---------------------------------------------------------------------------
create table sys_user_post
(
    user_id      bigint      not null references sys_user (id) on delete cascade,
    post_id      bigint      not null references sys_post (id) on delete cascade,
    created_time timestamptz not null default now(),
    created_id   bigint,
    primary key (user_id, post_id)
);

comment on table sys_user_post is '用户-岗位关联；纯关联表，只记录授予时间';

-- ---------------------------------------------------------------------------
-- 6. 权限码：字典 / 参数 / 岗位
-- ---------------------------------------------------------------------------
insert into sys_permission (code, name, type, module)
select v.code, v.name, 'API', v.module
from (values ('system:dict:list', '字典-查询', '数据字典'),
             ('system:dict:create', '字典-新增', '数据字典'),
             ('system:dict:update', '字典-修改', '数据字典'),
             ('system:dict:delete', '字典-删除', '数据字典'),
             ('system:config:list', '参数-查询', '参数配置'),
             ('system:config:create', '参数-新增', '参数配置'),
             ('system:config:update', '参数-修改', '参数配置'),
             ('system:config:delete', '参数-删除', '参数配置'),
             ('system:post:list', '岗位-查询', '岗位管理'),
             ('system:post:create', '岗位-新增', '岗位管理'),
             ('system:post:update', '岗位-修改', '岗位管理'),
             ('system:post:delete', '岗位-删除', '岗位管理')) as v(code, name, module)
where not exists (select 1 from sys_permission p where p.code = v.code);

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN'
  and (p.code like 'system:dict:%'
    or p.code like 'system:config:%'
    or p.code like 'system:post:%')
  and not exists (select 1
                  from sys_role_permission x
                  where x.role_id = r.id
                    and x.permission_id = p.id);
