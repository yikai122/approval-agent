-- 运行层：实例 / 节点实例 / 人工任务 / 操作记录 / Agent 作业
-- 对齐 docs/external/dbdd.md 4.1.2。
--
-- 说明：流程定义引擎尚未接入，本期实例的 flow_version_id 允许为空，
-- flow_code 使用内置编码（PURCHASE_DEFAULT / EXPENSE_DEFAULT），
-- 后续接入定义层时回填。

create table approval_instance
(
    id                           bigserial primary key,
    uuid                         varchar(36) not null default gen_random_uuid()::text,
    request_id                   bigint      not null,
    flow_version_id              bigint,
    flow_code                    varchar(64) not null,
    flow_version_no              integer     not null default 1,
    flow_definition_snapshot     jsonb       not null default '{}'::jsonb,
    current_state                varchar(32) not null default 'PENDING',
    current_node_instance_id     bigint,
    state_version                integer     not null default 0,
    current_node_code            varchar(64),
    current_request_revision_id  bigint,
    round_no                     integer     not null default 1,
    deadline_at                  timestamptz,
    terminal_reason              varchar(64),
    variables                    jsonb       not null default '{}'::jsonb,
    started_at                   timestamptz not null default now(),
    closed_at                    timestamptz,
    is_deleted                   boolean     not null default false,
    deleted_time                 timestamptz,
    created_time                 timestamptz not null default now(),
    updated_time                 timestamptz not null default now(),
    created_id                   bigint,
    updated_id                   bigint,
    deleted_id                   bigint,
    constraint uq_approval_instance_uuid unique (uuid),
    constraint uq_approval_instance_request unique (request_id),
    constraint fk_approval_instance_request_id foreign key (request_id) references approval_request (id),
    constraint fk_approval_instance_flow_version_id
        foreign key (flow_version_id) references approval_flow_version (id),
    constraint fk_approval_instance_revision_id
        foreign key (current_request_revision_id) references approval_request_revision (id)
);

create index ix_approval_instance_state_created on approval_instance (current_state, created_time);
create index ix_approval_instance_current_node on approval_instance (current_node_instance_id);

create table approval_node_instance
(
    id                  bigserial primary key,
    uuid                varchar(36) not null default gen_random_uuid()::text,
    instance_id         bigint      not null,
    flow_version_id     bigint,
    flow_version_no     integer     not null default 1,
    node_definition_id  bigint,
    node_code           varchar(64) not null,
    node_type           varchar(32) not null,
    node_name           varchar(64) not null,
    request_revision_id bigint      not null,
    round_no            integer     not null default 1,
    completion_mode     varchar(16) not null default 'ANY',
    state               varchar(32) not null default 'WAITING',
    started_at          timestamptz,
    finished_at         timestamptz,
    result_summary      jsonb,
    is_deleted          boolean     not null default false,
    deleted_time        timestamptz,
    created_time        timestamptz not null default now(),
    updated_time        timestamptz not null default now(),
    created_id          bigint,
    updated_id          bigint,
    deleted_id          bigint,
    constraint uq_approval_node_instance_uuid unique (uuid),
    constraint fk_approval_node_instance_instance_id foreign key (instance_id) references approval_instance (id),
    constraint fk_approval_node_instance_flow_version_id
        foreign key (flow_version_id) references approval_flow_version (id),
    constraint fk_approval_node_instance_definition_id
        foreign key (node_definition_id) references approval_node_definition (id),
    constraint fk_approval_node_instance_revision_id
        foreign key (request_revision_id) references approval_request_revision (id)
);

create index ix_approval_node_instance_instance_round
    on approval_node_instance (instance_id, round_no, id);
create index ix_approval_node_instance_state_created
    on approval_node_instance (state, created_time);

create table approval_task
(
    id                 bigserial primary key,
    uuid               varchar(36)  not null default gen_random_uuid()::text,
    instance_id        bigint       not null,
    node_instance_id   bigint       not null,
    request_revision_id bigint      not null,
    decision_id        bigint,
    creation_reason    varchar(32)  not null,
    handoff_summary    varchar(255) not null,
    summary_source     varchar(16)  not null default 'RULE_TEMPLATE',
    summary_version    varchar(32),
    round_no           integer      not null default 1,
    assignee_user_id   bigint       not null,
    assignee_name      varchar(64)  not null,
    assignee_snapshot  jsonb        not null default '{}'::jsonb,
    status             varchar(32)  not null default 'PENDING',
    close_reason       varchar(32),
    action_version     integer      not null default 0,
    completed_at       timestamptz,
    is_deleted         boolean      not null default false,
    deleted_time       timestamptz,
    created_time       timestamptz  not null default now(),
    updated_time       timestamptz  not null default now(),
    created_id         bigint,
    updated_id         bigint,
    deleted_id         bigint,
    constraint uq_approval_task_uuid unique (uuid),
    constraint uq_approval_task_assignee unique (node_instance_id, assignee_user_id),
    constraint fk_approval_task_instance_id foreign key (instance_id) references approval_instance (id),
    constraint fk_approval_task_node_instance_id
        foreign key (node_instance_id) references approval_node_instance (id),
    constraint fk_approval_task_revision_id
        foreign key (request_revision_id) references approval_request_revision (id),
    constraint fk_approval_task_assignee_user_id foreign key (assignee_user_id) references sys_user (id)
);

create index ix_approval_task_assignee_status on approval_task (assignee_user_id, status, created_time);
create index ix_approval_task_instance_round on approval_task (instance_id, round_no);
create index ix_approval_task_node_status on approval_task (node_instance_id, status);

create table approval_action_record
(
    id                  bigserial primary key,
    uuid                varchar(36) not null default gen_random_uuid()::text,
    instance_id         bigint      not null,
    node_instance_id    bigint,
    task_id             bigint,
    request_revision_id bigint      not null,
    actor_type          varchar(16) not null,
    actor_id            varchar(64),
    operator_user_id    bigint,
    agent_run_id        bigint,
    draft_ref           varchar(64),
    action_type         varchar(64) not null,
    opinion             text,
    from_state          varchar(32),
    to_state            varchar(32),
    idempotency_key     varchar(128) not null,
    is_deleted          boolean     not null default false,
    deleted_time        timestamptz,
    created_time        timestamptz not null default now(),
    updated_time        timestamptz not null default now(),
    created_id          bigint,
    updated_id          bigint,
    deleted_id          bigint,
    constraint uq_approval_action_record_uuid unique (uuid),
    constraint uq_approval_action_record_idem unique (idempotency_key),
    constraint fk_approval_action_record_instance_id foreign key (instance_id) references approval_instance (id),
    constraint fk_approval_action_record_node_instance_id
        foreign key (node_instance_id) references approval_node_instance (id),
    constraint fk_approval_action_record_task_id foreign key (task_id) references approval_task (id),
    constraint fk_approval_action_record_revision_id
        foreign key (request_revision_id) references approval_request_revision (id),
    constraint fk_approval_action_record_operator_id foreign key (operator_user_id) references sys_user (id)
);

create index ix_approval_action_record_instance_created
    on approval_action_record (instance_id, created_time);

create table approval_job
(
    id                  bigserial primary key,
    uuid                varchar(36) not null default gen_random_uuid()::text,
    request_id          bigint      not null,
    instance_id         bigint      not null,
    node_instance_id    bigint      not null,
    request_revision_id bigint      not null,
    idempotency_key     varchar(128) not null,
    status              varchar(32) not null default 'queued',
    stage               varchar(32),
    attempt_no          integer     not null default 1,
    error_code          varchar(64),
    error_message       text,
    started_at          timestamptz,
    finished_at         timestamptz,
    is_deleted          boolean     not null default false,
    deleted_time        timestamptz,
    created_time        timestamptz not null default now(),
    updated_time        timestamptz not null default now(),
    created_id          bigint,
    updated_id          bigint,
    deleted_id          bigint,
    constraint uq_approval_job_uuid unique (uuid),
    constraint uq_approval_job_idem unique (idempotency_key),
    constraint fk_approval_job_request_id foreign key (request_id) references approval_request (id),
    constraint fk_approval_job_instance_id foreign key (instance_id) references approval_instance (id),
    constraint fk_approval_job_node_instance_id foreign key (node_instance_id) references approval_node_instance (id),
    constraint fk_approval_job_revision_id foreign key (request_revision_id) references approval_request_revision (id)
);

create index ix_approval_job_request_status on approval_job (request_id, status);
create index ix_approval_job_node_status on approval_job (node_instance_id, status);

create table approval_agent_node_round
(
    id               bigserial primary key,
    uuid             varchar(36) not null default gen_random_uuid()::text,
    instance_id      bigint      not null,
    node_instance_id bigint      not null,
    profile_code     varchar(32) not null default 'PRE_REVIEW',
    job_id           bigint      not null,
    round_no         integer     not null default 1,
    attempt_no       integer     not null default 1,
    status           varchar(32) not null default 'QUEUED',
    started_at       timestamptz,
    finished_at      timestamptz,
    is_deleted       boolean     not null default false,
    deleted_time     timestamptz,
    created_time     timestamptz not null default now(),
    updated_time     timestamptz not null default now(),
    created_id       bigint,
    updated_id       bigint,
    deleted_id       bigint,
    constraint uq_approval_agent_node_round_uuid unique (uuid),
    constraint uq_approval_agent_node_round_seq unique (node_instance_id, round_no, attempt_no),
    constraint uq_approval_agent_node_round_job unique (job_id),
    constraint fk_approval_agent_node_round_instance_id
        foreign key (instance_id) references approval_instance (id),
    constraint fk_approval_agent_node_round_node_instance_id
        foreign key (node_instance_id) references approval_node_instance (id),
    constraint fk_approval_agent_node_round_job_id foreign key (job_id) references approval_job (id)
);

-- ============================================================
-- 迁移已有 approval_step 数据
-- ============================================================

insert into approval_instance (request_id, flow_code, flow_version_no, current_state,
                               current_request_revision_id, started_at, closed_at, terminal_reason)
select r.id,
       case when r.request_type = 'EXPENSE_REIMBURSEMENT' then 'EXPENSE_DEFAULT' else 'PURCHASE_DEFAULT' end,
       1,
       r.status,
       r.current_revision_id,
       r.submitted_at,
       r.finished_at,
       case r.status when 'APPROVED' then 'FINAL_APPROVED'
                     when 'REJECTED' then 'FINAL_REJECTED'
                     when 'WITHDRAWN' then 'APPLICANT_CANCELED' end
  from approval_request r;

insert into approval_node_instance (instance_id, node_code, node_type, node_name,
                                    request_revision_id, round_no, state,
                                    started_at, finished_at)
select i.id,
       'STEP_' || s.step_no,
       'MANUAL_APPROVAL',
       s.step_name,
       r.current_revision_id,
       1,
       case s.status
           when 'PENDING' then 'WAITING'
           when 'APPROVED' then 'COMPLETED'
           when 'REJECTED' then 'FAILED'
           else 'SKIPPED'
       end,
       s.decided_at,
       s.decided_at
  from approval_step s
  join approval_request r on r.id = s.request_id
  join approval_instance i on i.request_id = s.request_id;

insert into approval_task (instance_id, node_instance_id, request_revision_id, creation_reason,
                           handoff_summary, round_no, assignee_user_id, assignee_name,
                           status, close_reason, completed_at)
select n.instance_id,
       n.id,
       n.request_revision_id,
       'BASELINE_FALLBACK',
       '历史数据迁移',
       1,
       s.approver_id,
       s.approver_name,
       case s.status when 'PENDING' then 'PENDING' else 'DONE' end,
       null,
       s.decided_at
  from approval_step s
  join approval_request r on r.id = s.request_id
  join approval_node_instance n
    on n.instance_id = (select id from approval_instance where request_id = s.request_id)
   and n.node_code = 'STEP_' || s.step_no;

-- 当前节点指向请求的当前步骤
update approval_instance i
   set current_node_instance_id = n.id,
       current_node_code = n.node_code
  from approval_node_instance n, approval_request r
 where n.instance_id = i.id
   and r.id = i.request_id
   and n.node_code = 'STEP_' || r.current_step
   and r.status = 'PENDING';

update approval_instance i
   set current_node_code = null
  from approval_request r
 where i.request_id = r.id
   and r.status <> 'PENDING';

-- 历史操作无独立审计明细，迁移后不再保留 step 表
drop table approval_step;
