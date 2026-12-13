-- V28：账号安全与可观测——登录日志、MFA 恢复码、密码历史、会话元数据
--
-- 对应 docs/permission-design.md 7.2。日志/凭证/会话表不做软删除，
-- 应用账号对只追加表撤销 UPDATE/DELETE。

-- ---------------------------------------------------------------------------
-- 1. 登录日志（只追加）
-- ---------------------------------------------------------------------------
create table sys_login_log
(
    id         bigserial primary key,
    user_id    bigint references sys_user (id) on delete set null,
    username   varchar(64)  not null,
    ip         varchar(64),
    user_agent varchar(512),
    result     varchar(16)  not null,
    message    varchar(255),
    login_time timestamptz  not null default now()
);

create index ix_sys_login_log_username_time on sys_login_log (username, login_time desc);
create index ix_sys_login_log_user_time on sys_login_log (user_id, login_time desc);
create index ix_sys_login_log_time on sys_login_log (login_time);

alter table sys_login_log
    add constraint ck_sys_login_log_result check (result in ('SUCCESS', 'FAILURE'));
comment on table sys_login_log is '登录明细，只追加；按账号/时间检索，保留 180 天';

-- ---------------------------------------------------------------------------
-- 2. MFA 一次性恢复码（只存哈希）
-- ---------------------------------------------------------------------------
create table sys_user_mfa_recovery_code
(
    id          bigserial primary key,
    user_id     bigint      not null references sys_user (id) on delete cascade,
    code_hash   varchar(64) not null,
    batch_no    varchar(36) not null,
    used_time   timestamptz,
    created_time timestamptz not null default now()
);

create index ix_sys_user_mfa_recovery_code_user
    on sys_user_mfa_recovery_code (user_id) where used_time is null;

comment on table sys_user_mfa_recovery_code is 'MFA 恢复码，只存 SHA-256；每批 10 个，使用后写 used_time';

-- ---------------------------------------------------------------------------
-- 3. 密码历史（只追加）
-- ---------------------------------------------------------------------------
create table sys_password_history
(
    id            bigserial primary key,
    user_id       bigint       not null references sys_user (id) on delete cascade,
    password_hash varchar(100) not null,
    created_time  timestamptz  not null default now()
);

create index ix_sys_password_history_user_time on sys_password_history (user_id, created_time desc);

comment on table sys_password_history is '密码历史，最近 5 次不可复用；只追加';

-- ---------------------------------------------------------------------------
-- 4. 在线会话元数据
-- ---------------------------------------------------------------------------
create table sys_user_session
(
    id               bigserial primary key,
    uuid             varchar(36) not null default gen_random_uuid()::text,
    session_id_hash  varchar(64) not null,
    user_id          bigint      not null references sys_user (id) on delete cascade,
    ip               varchar(64),
    user_agent       varchar(512),
    login_time       timestamptz not null default now(),
    last_access_time timestamptz,
    expires_time     timestamptz not null,
    revoked_time     timestamptz,
    revoked_by       bigint
);

create unique index uq_sys_user_session_uuid on sys_user_session (uuid);
create unique index uq_sys_user_session_sid on sys_user_session (session_id_hash);
create index ix_sys_user_session_user on sys_user_session (user_id) where revoked_time is null;
create index ix_sys_user_session_expires on sys_user_session (expires_time);

comment on table sys_user_session is '在线会话元数据与吊销状态；session_id 只存哈希';

-- ---------------------------------------------------------------------------
-- 5. 只追加：撤销应用账号的改写权限（角色不存在时跳过，便于本地库）
-- ---------------------------------------------------------------------------
do $$
begin
    if exists (select 1 from pg_roles where rolname = 'approval_app') then
        execute 'revoke update, delete on sys_login_log from approval_app';
        execute 'revoke update, delete on sys_password_history from approval_app';
    end if;
end $$;
