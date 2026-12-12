-- 参考数据层：供应商 / 发票 / 部门预算 / 制度文本
-- 对齐 docs/external/spring/reference.md（S20–S23），并补 order_header_change.vendor_id
-- 说明：4 张表全部为只读参考数据，写入只由导入脚本按快照进行；应用侧不写。

-- ============================================================
-- 一、approval_ref_vendor
-- ============================================================
create table approval_ref_vendor
(
    id                bigserial primary key,
    uuid              varchar(36)  not null default gen_random_uuid()::text,
    vendor_code       varchar(64)  not null,
    name              varchar(255) not null,
    normalized_name   varchar(255) not null,
    status            smallint     not null default 0,
    source_system     varchar(64)  not null,
    source_snapshot   varchar(64)  not null,
    source_record_id  varchar(64)  not null,
    source_checksum   varchar(128),
    is_synthetic      boolean      not null default true,
    is_deleted        boolean      not null default false,
    deleted_time      timestamptz,
    created_time      timestamptz  not null default now(),
    updated_time      timestamptz  not null default now(),
    created_id        bigint,
    updated_id        bigint,
    deleted_id        bigint,
    constraint uq_approval_ref_vendor_uuid unique (uuid),
    constraint uq_approval_ref_vendor_source unique (source_system, source_snapshot, source_record_id)
);

create index ix_approval_ref_vendor_normalized_name on approval_ref_vendor (normalized_name);
create index ix_approval_ref_vendor_status on approval_ref_vendor (status) where is_deleted = false;

-- ============================================================
-- 二、approval_ref_invoice
-- ============================================================
create table approval_ref_invoice
(
    id                bigserial primary key,
    uuid              varchar(36)    not null default gen_random_uuid()::text,
    invoice_no        varchar(64)    not null,
    vendor_id         bigint         not null,
    amount            numeric(18, 2) not null,
    currency          varchar(8)     not null default 'CNY',
    invoice_date      date           not null,
    status            varchar(32)    not null,
    source_system     varchar(64)    not null,
    source_snapshot   varchar(64)    not null,
    source_record_id  varchar(64)    not null,
    source_checksum   varchar(128),
    is_synthetic      boolean        not null default true,
    is_deleted        boolean        not null default false,
    deleted_time      timestamptz,
    created_time      timestamptz    not null default now(),
    updated_time      timestamptz    not null default now(),
    created_id        bigint,
    updated_id        bigint,
    deleted_id        bigint,
    constraint uq_approval_ref_invoice_uuid unique (uuid),
    constraint uq_approval_ref_invoice_source unique (source_system, source_snapshot, source_record_id),
    constraint fk_approval_ref_invoice_vendor_id
        foreign key (vendor_id) references approval_ref_vendor (id)
);

create index ix_approval_ref_invoice_vendor_no on approval_ref_invoice (vendor_id, invoice_no);
create index ix_approval_ref_invoice_date on approval_ref_invoice (invoice_date);

-- ============================================================
-- 三、approval_ref_budget
-- ============================================================
create table approval_ref_budget
(
    id             bigserial primary key,
    uuid           varchar(36)    not null default gen_random_uuid()::text,
    dept_id        bigint         not null,
    period_code    varchar(16)    not null,
    total_amount   numeric(18, 2) not null,
    used_amount    numeric(18, 2) not null default 0,
    version_no     integer        not null default 1,
    status         smallint       not null default 0,
    is_synthetic   boolean        not null default true,
    is_deleted     boolean        not null default false,
    deleted_time   timestamptz,
    created_time   timestamptz    not null default now(),
    updated_time   timestamptz    not null default now(),
    created_id     bigint,
    updated_id     bigint,
    deleted_id     bigint,
    constraint uq_approval_ref_budget_uuid unique (uuid),
    constraint uq_approval_ref_budget_period unique (dept_id, period_code, version_no),
    constraint fk_approval_ref_budget_dept_id foreign key (dept_id) references sys_dept (id)
);

create index ix_approval_ref_budget_dept_period_status
    on approval_ref_budget (dept_id, period_code, status);

-- ============================================================
-- 四、approval_ref_policy
-- ============================================================
create table approval_ref_policy
(
    id              bigserial primary key,
    uuid            varchar(36)  not null default gen_random_uuid()::text,
    policy_code     varchar(64)  not null,
    title           varchar(255) not null,
    version_no      integer      not null default 1,
    effective_from  date         not null,
    effective_to    date,
    content         text         not null,
    source_name     varchar(128) not null,
    source_url      varchar(512),
    checksum        varchar(128) not null,
    status          smallint     not null default 0,
    is_deleted      boolean      not null default false,
    deleted_time    timestamptz,
    created_time    timestamptz  not null default now(),
    updated_time    timestamptz  not null default now(),
    created_id      bigint,
    updated_id      bigint,
    deleted_id      bigint,
    constraint uq_approval_ref_policy_uuid unique (uuid),
    constraint uq_approval_ref_policy_code unique (policy_code, version_no)
);

create index ix_approval_ref_policy_code_status on approval_ref_policy (policy_code, status);
create index ix_approval_ref_policy_effective on approval_ref_policy (effective_from, effective_to);

-- ============================================================
-- 五、单据头补供应商引用（此前因参考表未建而缺列）
-- ============================================================
alter table order_header_change
    add column vendor_id bigint;

alter table order_header_change
    add constraint fk_order_header_change_vendor_id
        foreign key (vendor_id) references approval_ref_vendor (id) on delete set null;

create index ix_order_header_change_vendor on order_header_change (vendor_id);
