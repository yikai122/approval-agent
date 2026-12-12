-- 单据头 / 修订 / 明细
-- 对齐 docs/external/dbdd.md 4.1.2：request 只保留身份与状态，内容进修订，行项目进明细。

-- ============================================================
-- 一、单据头扩展
-- ============================================================

create table approval_request_revision
(
    id                bigserial primary key,
    uuid              varchar(36)    not null default gen_random_uuid()::text,
    request_id        bigint         not null,
    revision_no       integer        not null,
    applicant_dept_id bigint,
    title             varchar(255)   not null,
    invoice_no        varchar(64),
    invoice_date      date,
    currency          varchar(8)     not null default 'CNY',
    total_amount      numeric(18, 2) not null default 0,
    reason            text,
    business_fields   jsonb          not null default '{}'::jsonb,
    is_synthetic      boolean        not null default true,
    dataset_version   varchar(32),
    submitted_at      timestamptz    not null,
    is_deleted        boolean        not null default false,
    deleted_time      timestamptz,
    created_time      timestamptz    not null default now(),
    updated_time      timestamptz    not null default now(),
    created_id        bigint,
    updated_id        bigint,
    deleted_id        bigint,
    constraint uq_approval_request_revision_uuid unique (uuid),
    constraint uq_approval_request_revision_no unique (request_id, revision_no),
    constraint fk_approval_request_revision_request_id
        foreign key (request_id) references approval_request (id),
    constraint fk_approval_request_revision_dept_id
        foreign key (applicant_dept_id) references sys_department (id)
);

create index ix_approval_request_revision_dept_submitted
    on approval_request_revision (applicant_dept_id, submitted_at) where is_deleted = false;

create table approval_request_line
(
    id                  bigserial primary key,
    uuid                varchar(36)    not null default gen_random_uuid()::text,
    request_revision_id bigint         not null,
    line_no             integer        not null,
    line_type           varchar(32)    not null,
    item_name           varchar(255)   not null,
    description         text,
    quantity            numeric(18, 4) not null default 1,
    unit_price          numeric(18, 2) not null default 0,
    amount              numeric(18, 2) not null default 0,
    business_fields     jsonb          not null default '{}'::jsonb,
    is_deleted          boolean        not null default false,
    deleted_time        timestamptz,
    created_time        timestamptz    not null default now(),
    updated_time        timestamptz    not null default now(),
    created_id          bigint,
    updated_id          bigint,
    deleted_id          bigint,
    constraint uq_approval_request_line_uuid unique (uuid),
    constraint uq_approval_request_line_no unique (request_revision_id, line_no),
    constraint fk_approval_request_line_revision_id
        foreign key (request_revision_id) references approval_request_revision (id) on delete cascade
);

-- ============================================================
-- 二、迁移现有单据到修订模型
-- ============================================================

alter table approval_request
    add column request_no varchar(64),
    add column request_type varchar(32),
    add column document_status varchar(32) not null default 'SUBMITTED',
    add column current_revision_id bigint,
    add column applicant_user_id bigint;

insert into approval_request_revision
    (request_id, revision_no, applicant_dept_id, title, total_amount, reason, submitted_at, created_id)
select r.id,
       1,
       r.department_id,
       r.title,
       coalesce(r.amount, 0),
       r.content,
       r.submitted_at,
       r.created_id
  from approval_request r;

update approval_request r
   set current_revision_id = rev.id,
       request_no = 'AP' || to_char(r.created_time, 'YYYYMMDD') || lpad(r.id::text, 4, '0'),
       request_type = case
                          when r.category = 'EXPENSE' then 'EXPENSE_REIMBURSEMENT'
                          else 'PURCHASE'
                      end,
       applicant_user_id = r.applicant_id
  from approval_request_revision rev
 where rev.request_id = r.id
   and rev.revision_no = 1;

alter table approval_request
    alter column request_no set not null,
    alter column request_type set not null,
    alter column applicant_user_id set not null;

alter table approval_request
    add constraint uq_approval_request_no unique (request_no),
    add constraint fk_approval_request_current_revision_id
        foreign key (current_revision_id) references approval_request_revision (id),
    add constraint fk_approval_request_applicant_user_id
        foreign key (applicant_user_id) references sys_user (id),
    add constraint ck_approval_request_type
        check (request_type in ('PURCHASE', 'EXPENSE_REIMBURSEMENT')),
    add constraint ck_approval_request_document_status
        check (document_status in ('DRAFT', 'SUBMITTED', 'RETURNED', 'CLOSED'));

-- 内容字段移入修订，单据头不再保留
alter table approval_request
    drop column title,
    drop column category,
    drop column content,
    drop column amount;
