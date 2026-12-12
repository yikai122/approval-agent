-- 统一表结构规范 + 流程定义层
-- 规范见 docs/db-conventions.md，对齐 docs/external/dbdd.md
--
-- 注意：V1/V2 中带 `where deleted = 0` 的部分索引会随 `deleted` 列删除而自动消失，
-- 因此这里不重命名，而是先删列，再按 `is_deleted = false` 重建。

-- ============================================================
-- 一、已有表规范化
-- ============================================================

-- sys_user
alter table sys_user rename column created_at to created_time;
alter table sys_user rename column updated_at to updated_time;
alter table sys_user add column uuid varchar(36) not null default gen_random_uuid()::text;
alter table sys_user add column is_deleted boolean not null default false;
alter table sys_user add column deleted_time timestamptz;
alter table sys_user add column created_id bigint;
alter table sys_user add column updated_id bigint;
alter table sys_user add column deleted_id bigint;
update sys_user set is_deleted = true, deleted_time = updated_time where deleted = 1;
alter table sys_user drop column deleted;
alter table sys_user add constraint uq_sys_user_uuid unique (uuid);
create unique index uq_sys_user_username on sys_user (username) where is_deleted = false;
create index ix_sys_user_department on sys_user (department_id) where is_deleted = false;

-- sys_role
alter table sys_role rename column created_at to created_time;
alter table sys_role rename column updated_at to updated_time;
alter table sys_role add column uuid varchar(36) not null default gen_random_uuid()::text;
alter table sys_role add column is_deleted boolean not null default false;
alter table sys_role add column deleted_time timestamptz;
alter table sys_role add column created_id bigint;
alter table sys_role add column updated_id bigint;
alter table sys_role add column deleted_id bigint;
update sys_role set is_deleted = true, deleted_time = updated_time where deleted = 1;
alter table sys_role drop column deleted;
alter table sys_role add constraint uq_sys_role_uuid unique (uuid);
create unique index uq_sys_role_code on sys_role (code) where is_deleted = false;

-- sys_department
alter table sys_department rename column created_at to created_time;
alter table sys_department rename column updated_at to updated_time;
alter table sys_department add column uuid varchar(36) not null default gen_random_uuid()::text;
alter table sys_department add column is_deleted boolean not null default false;
alter table sys_department add column deleted_time timestamptz;
alter table sys_department add column created_id bigint;
alter table sys_department add column updated_id bigint;
alter table sys_department add column deleted_id bigint;
update sys_department set is_deleted = true, deleted_time = updated_time where deleted = 1;
alter table sys_department drop column deleted;
alter table sys_department add constraint uq_sys_department_uuid unique (uuid);
create unique index uq_sys_department_code on sys_department (code) where is_deleted = false;

-- sys_permission（无更新与软删除）
alter table sys_permission rename column created_at to created_time;
alter table sys_permission add column uuid varchar(36) not null default gen_random_uuid()::text;
alter table sys_permission add column is_deleted boolean not null default false;
alter table sys_permission add column deleted_time timestamptz;
alter table sys_permission add column updated_time timestamptz not null default now();
alter table sys_permission add column created_id bigint;
alter table sys_permission add column updated_id bigint;
alter table sys_permission add column deleted_id bigint;
alter table sys_permission add constraint uq_sys_permission_uuid unique (uuid);
create unique index uq_sys_permission_code on sys_permission (code);

-- sys_audit_log（只追加）
alter table sys_audit_log rename column created_at to created_time;
alter table sys_audit_log add column uuid varchar(36) not null default gen_random_uuid()::text;
alter table sys_audit_log add column is_deleted boolean not null default false;
alter table sys_audit_log add column deleted_time timestamptz;
alter table sys_audit_log add column updated_time timestamptz not null default now();
alter table sys_audit_log add column created_id bigint;
alter table sys_audit_log add column updated_id bigint;
alter table sys_audit_log add column deleted_id bigint;
alter table sys_audit_log add constraint uq_sys_audit_log_uuid unique (uuid);
alter index idx_sys_audit_log_created_at rename to ix_sys_audit_log_created_time;
alter index idx_sys_audit_log_actor rename to ix_sys_audit_log_actor;

-- approval_request
alter table approval_request rename column created_at to created_time;
alter table approval_request rename column updated_at to updated_time;
alter table approval_request add column uuid varchar(36) not null default gen_random_uuid()::text;
alter table approval_request add column is_deleted boolean not null default false;
alter table approval_request add column deleted_time timestamptz;
alter table approval_request add column created_id bigint;
alter table approval_request add column updated_id bigint;
alter table approval_request add column deleted_id bigint;
update approval_request set is_deleted = true, deleted_time = updated_time where deleted = 1;
alter table approval_request drop column deleted;
alter table approval_request add constraint uq_approval_request_uuid unique (uuid);
create index ix_approval_request_applicant on approval_request (applicant_id) where is_deleted = false;
create index ix_approval_request_status on approval_request (status) where is_deleted = false;
create index ix_approval_request_approver
    on approval_request (current_approver_id, status) where is_deleted = false;

-- approval_step（只追加）
alter table approval_step rename column created_at to created_time;
alter table approval_step add column uuid varchar(36) not null default gen_random_uuid()::text;
alter table approval_step add column is_deleted boolean not null default false;
alter table approval_step add column deleted_time timestamptz;
alter table approval_step add column updated_time timestamptz not null default now();
alter table approval_step add column created_id bigint;
alter table approval_step add column updated_id bigint;
alter table approval_step add column deleted_id bigint;
alter table approval_step add constraint uq_approval_step_uuid unique (uuid);
alter index idx_approval_step_request rename to ix_approval_step_request;
alter index idx_approval_step_approver rename to ix_approval_step_approver;

-- ============================================================
-- 二、流程定义层（5 张）
-- ============================================================

create table approval_flow
(
    id             bigserial primary key,
    uuid           varchar(36) not null default gen_random_uuid()::text,
    code           varchar(64) not null,
    name           varchar(128) not null,
    request_type   varchar(32) not null,
    status         smallint    not null default 0,
    description    text,
    is_deleted     boolean     not null default false,
    deleted_time   timestamptz,
    created_time   timestamptz not null default now(),
    updated_time   timestamptz not null default now(),
    created_id     bigint,
    updated_id     bigint,
    deleted_id     bigint,
    constraint uq_approval_flow_uuid unique (uuid),
    constraint uq_approval_flow_code unique (code),
    constraint fk_approval_flow_created_id foreign key (created_id) references sys_user (id),
    constraint fk_approval_flow_updated_id foreign key (updated_id) references sys_user (id),
    constraint ck_approval_flow_request_type check (request_type in ('PURCHASE', 'EXPENSE_REIMBURSEMENT'))
);

create index ix_approval_flow_status on approval_flow (status) where is_deleted = false;

create table approval_flow_version
(
    id                  bigserial primary key,
    uuid                varchar(36) not null default gen_random_uuid()::text,
    flow_id             bigint      not null,
    version_no          integer     not null,
    status              varchar(32) not null default 'DRAFT',
    start_node_code     varchar(64) not null,
    definition_snapshot jsonb       not null,
    published_at        timestamptz,
    is_deleted          boolean     not null default false,
    deleted_time        timestamptz,
    created_time        timestamptz not null default now(),
    updated_time        timestamptz not null default now(),
    created_id          bigint,
    updated_id          bigint,
    deleted_id          bigint,
    constraint uq_approval_flow_version_uuid unique (uuid),
    constraint uq_approval_flow_version_no unique (flow_id, version_no),
    constraint fk_approval_flow_version_flow_id foreign key (flow_id) references approval_flow (id),
    constraint ck_approval_flow_version_status check (status in ('DRAFT', 'PUBLISHED', 'DISABLED'))
);

create index ix_approval_flow_version_status on approval_flow_version (status) where is_deleted = false;

create table approval_node_definition
(
    id              bigserial primary key,
    uuid            varchar(36) not null default gen_random_uuid()::text,
    flow_version_id bigint      not null,
    node_code       varchar(64) not null,
    node_type       varchar(32) not null,
    name            varchar(128) not null,
    "order"         integer     not null default 0,
    config          jsonb       not null default '{}'::jsonb,
    is_deleted      boolean     not null default false,
    deleted_time    timestamptz,
    created_time    timestamptz not null default now(),
    updated_time    timestamptz not null default now(),
    created_id      bigint,
    updated_id      bigint,
    deleted_id      bigint,
    constraint uq_approval_node_definition_uuid unique (uuid),
    constraint uq_approval_node_definition_code unique (flow_version_id, node_code),
    constraint fk_approval_node_definition_flow_version_id
        foreign key (flow_version_id) references approval_flow_version (id),
    constraint ck_approval_node_definition_type
        check (node_type in ('SUBMIT', 'AGENT', 'MANUAL_APPROVAL', 'END'))
);

create index ix_approval_node_definition_flow_order
    on approval_node_definition (flow_version_id, "order") where is_deleted = false;

create table approval_transition_definition
(
    id              bigserial primary key,
    uuid            varchar(36) not null default gen_random_uuid()::text,
    flow_version_id bigint      not null,
    from_node_id    bigint      not null,
    to_node_id      bigint      not null,
    condition_type  varchar(32) not null,
    condition_expr  jsonb,
    priority        integer     not null default 0,
    extended_config jsonb,
    is_deleted      boolean     not null default false,
    deleted_time    timestamptz,
    created_time    timestamptz not null default now(),
    updated_time    timestamptz not null default now(),
    created_id      bigint,
    updated_id      bigint,
    deleted_id      bigint,
    constraint uq_approval_transition_definition_uuid unique (uuid),
    constraint fk_approval_transition_definition_flow_version_id
        foreign key (flow_version_id) references approval_flow_version (id),
    constraint fk_approval_transition_definition_from_node_id
        foreign key (from_node_id) references approval_node_definition (id),
    constraint fk_approval_transition_definition_to_node_id
        foreign key (to_node_id) references approval_node_definition (id)
);

create index ix_approval_transition_definition_flow_from_priority
    on approval_transition_definition (flow_version_id, from_node_id, priority) where is_deleted = false;

create table approval_assignee_rule
(
    id                 bigserial primary key,
    uuid               varchar(36) not null default gen_random_uuid()::text,
    flow_version_id    bigint      not null,
    node_definition_id bigint      not null,
    rule_type          varchar(32) not null,
    source_id          bigint,
    fallback_config    jsonb,
    priority           integer     not null default 0,
    status             smallint    not null default 0,
    is_deleted         boolean     not null default false,
    deleted_time       timestamptz,
    created_time       timestamptz not null default now(),
    updated_time       timestamptz not null default now(),
    created_id         bigint,
    updated_id         bigint,
    deleted_id         bigint,
    constraint uq_approval_assignee_rule_uuid unique (uuid),
    constraint fk_approval_assignee_rule_flow_version_id
        foreign key (flow_version_id) references approval_flow_version (id),
    constraint fk_approval_assignee_rule_node_definition_id
        foreign key (node_definition_id) references approval_node_definition (id),
    constraint ck_approval_assignee_rule_type
        check (rule_type in ('USER', 'ROLE', 'DEPT', 'FALLBACK'))
);

create index ix_approval_assignee_rule_node_priority
    on approval_assignee_rule (node_definition_id, priority) where is_deleted = false;
create index ix_approval_assignee_rule_source
    on approval_assignee_rule (rule_type, source_id) where is_deleted = false;
