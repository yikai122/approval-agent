-- 组织架构与审批单
-- 说明：审批链路按「部门主管 → 系统管理员」两级，实际步骤在提交时固化到 approval_step，
-- 避免审批过程中主管变更导致链路漂移。

create table sys_department
(
    id         bigserial primary key,
    code       varchar(64) not null,
    name       varchar(64) not null,
    manager_id bigint references sys_user (id),
    remark     varchar(255),
    sort_no    int         not null default 0,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    deleted    smallint    not null default 0
);

create unique index uk_sys_department_code on sys_department (code) where deleted = 0;

alter table sys_user
    add column department_id bigint references sys_department (id);

create index idx_sys_user_department on sys_user (department_id) where deleted = 0;

insert into sys_permission (code, name, type)
values ('system:dept:list', '部门-查询', 'API'),
       ('system:dept:create', '部门-新增', 'API'),
       ('system:dept:update', '部门-修改', 'API'),
       ('system:dept:delete', '部门-删除', 'API'),
       ('approval:create', '审批单-提交', 'API'),
       ('approval:view', '审批单-查看', 'API'),
       ('approval:approve', '审批单-审批', 'API');

-- 管理员补齐新权限
insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN'
  and p.code in ('system:dept:list', 'system:dept:create', 'system:dept:update', 'system:dept:delete',
                 'approval:create', 'approval:view', 'approval:approve')
  and not exists (select 1 from sys_role_permission x
                  where x.role_id = r.id and x.permission_id = p.id);

-- 普通用户可发起、查看、审批（具体某一步由服务端校验是否为当前审批人）
insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'USER'
  and p.code in ('approval:create', 'approval:view', 'approval:approve')
  and not exists (select 1 from sys_role_permission x
                  where x.role_id = r.id and x.permission_id = p.id);

create table approval_request
(
    id                  bigserial primary key,
    title               varchar(200)   not null,
    category            varchar(32)    not null default 'GENERAL',
    content             varchar(2000),
    amount              numeric(14, 2),
    status              varchar(16)    not null default 'PENDING',
    applicant_id        bigint         not null references sys_user (id),
    applicant_name      varchar(64)    not null,
    department_id       bigint references sys_department (id),
    department_name     varchar(64),
    current_step        smallint       not null default 1,
    total_steps         smallint       not null default 0,
    current_approver_id bigint references sys_user (id),
    submitted_at        timestamptz    not null default now(),
    finished_at         timestamptz,
    created_at          timestamptz    not null default now(),
    updated_at          timestamptz    not null default now(),
    deleted             smallint       not null default 0
);

create index idx_approval_request_applicant on approval_request (applicant_id) where deleted = 0;
create index idx_approval_request_status on approval_request (status) where deleted = 0;
create index idx_approval_request_approver on approval_request (current_approver_id, status) where deleted = 0;

create table approval_step
(
    id            bigserial primary key,
    request_id    bigint      not null references approval_request (id) on delete cascade,
    step_no       smallint    not null,
    step_name     varchar(64) not null,
    approver_id   bigint      not null references sys_user (id),
    approver_name varchar(64) not null,
    status        varchar(16) not null default 'PENDING', -- PENDING / APPROVED / REJECTED / SKIPPED
    comment       varchar(500),
    decided_at    timestamptz,
    created_at    timestamptz not null default now()
);

create index idx_approval_step_request on approval_step (request_id, step_no);
create index idx_approval_step_approver on approval_step (approver_id, status);
