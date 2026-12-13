-- V19：引入节点库（第一步：只建新结构，不动旧表、不切代码）。
--
-- 背景：节点需要跨流程复用，“谁审这个节点”属于节点配置，不属于某条流程。
-- 因此把定义层拆成两层：
--   节点库 workflow_node + workflow_node_participant（谁来做、怎么做）
--   流程模板 workflow_package/process/activity/transition（按什么顺序、什么条件）
--
-- 本迁移只做结构与兼容：
--   1. 建节点库两张表；
--   2. workflow_activity 增加 node_id 引用；
--   3. 放宽 node_type 检查，允许 NODE（旧值 MANUAL_APPROVAL 等继续可用）。
--
-- 旧表 workflow_participant 在代码切换完成后由后续迁移删除（见 V20 计划）。

-- ---------------------------------------------------------------------------
-- 1. 节点库
-- ---------------------------------------------------------------------------
create table workflow_node
(
    id            bigserial primary key,
    uuid          varchar(36)  not null default gen_random_uuid()::text,
    code          varchar(64)  not null,
    name          varchar(128) not null,
    executor_type varchar(16)  not null,
    description   varchar(255),
    config        jsonb        not null default '{}'::jsonb,
    status        smallint     not null default 0,
    is_deleted    boolean      not null default false,
    deleted_time  timestamptz,
    created_time  timestamptz  not null default now(),
    updated_time  timestamptz  not null default now(),
    created_id    bigint,
    updated_id    bigint,
    deleted_id    bigint,
    constraint uq_workflow_node_uuid unique (uuid),
    constraint ck_workflow_node_executor check (executor_type in ('MANUAL', 'AGENT')),
    constraint ck_workflow_node_status check (status in (0, 1))
);

create unique index uq_workflow_node_code
    on workflow_node (code) where is_deleted = false;
create index ix_workflow_node_executor_status
    on workflow_node (executor_type, status) where is_deleted = false;

comment on table workflow_node is '节点库：可跨流程复用的节点定义，executor_type 决定由人工还是 Agent 执行';

-- ---------------------------------------------------------------------------
-- 2. 节点办理人配置（仅人工节点使用）
-- ---------------------------------------------------------------------------
create table workflow_node_participant
(
    id                   bigserial primary key,
    uuid                 varchar(36) not null default gen_random_uuid()::text,
    node_id              bigint      not null,
    rule_type            varchar(16) not null,
    source_id            bigint,
    dept_scope           varchar(16) not null default 'MANAGER',
    allow_self_approval  boolean     not null default false,
    priority             integer     not null default 0,
    status               smallint    not null default 0,
    is_deleted           boolean     not null default false,
    deleted_time         timestamptz,
    created_time         timestamptz not null default now(),
    updated_time         timestamptz not null default now(),
    created_id           bigint,
    updated_id           bigint,
    deleted_id           bigint,
    constraint uq_workflow_node_participant_uuid unique (uuid),
    constraint fk_workflow_node_participant_node_id
        foreign key (node_id) references workflow_node (id),
    constraint ck_workflow_node_participant_rule_type
        check (rule_type in ('USER', 'DEPT')),
    constraint ck_workflow_node_participant_dept_scope
        check (dept_scope in ('MANAGER', 'ALL'))
);

-- 自然键：同一节点的同一规则类型、同一来源只能配置一次；NULL 来源按 0 归一
create unique index uq_workflow_node_participant_rule
    on workflow_node_participant (node_id, rule_type, coalesce(source_id, 0))
    where is_deleted = false;
create index ix_workflow_node_participant_node_priority
    on workflow_node_participant (node_id, priority) where is_deleted = false;

comment on table workflow_node_participant is '人工节点办理人：选人（USER）或选部门（DEPT，可再选主管/全员）';

-- ---------------------------------------------------------------------------
-- 3. 流程内节点引用节点库
-- ---------------------------------------------------------------------------
alter table workflow_activity add column node_id bigint;

alter table workflow_activity
    add constraint fk_workflow_activity_node_id
        foreign key (node_id) references workflow_node (id);

create index ix_workflow_activity_node
    on workflow_activity (node_id) where is_deleted = false;

comment on column workflow_activity.node_id is
    '引用节点库；SUBMIT/END 等流程标记为空，发布时节点配置快照进 config';

-- ---------------------------------------------------------------------------
-- 4. 放宽 node_type 检查：允许 NODE，同时保留旧值以兼容在途定义
--
-- 旧约束名在多次改名后不确定，这里按定义内容匹配删除，避免依赖硬编码名称。
-- ---------------------------------------------------------------------------
do
$$
    declare
        con_name text;
    begin
        for con_name in
            select con.conname
            from pg_constraint con
                     join pg_class rel on rel.oid = con.conrelid
            where rel.relname = 'workflow_activity'
              and con.contype = 'c'
              and pg_get_constraintdef(con.oid) ilike '%node_type%'
            loop
                execute format('alter table workflow_activity drop constraint %I', con_name);
            end loop;
    end
$$;

alter table workflow_activity
    add constraint ck_workflow_activity_node_type
        check (node_type in ('SUBMIT', 'AGENT', 'MANUAL_APPROVAL', 'NODE', 'END'));
