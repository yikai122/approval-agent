-- V24：审计能力补全——可查、可追、只追加。
--
-- 1) 认证事件与业务操作同表，用 category 区分（AUTH / OPER）；
-- 2) 补齐接口与链路字段，trace_id 与 Nginx X-Request-Id、应用日志 MDC 对齐；
-- 3) 结构化变更前后值放 extra（jsonb），detail 保持自由文本以兼容既有数据；
-- 4) 新增 system:audit:list 权限，仅授予 ADMIN；
-- 5) 对应用账号撤销 UPDATE/DELETE，审计只追加。

alter table sys_audit_log add column if not exists category varchar(16) not null default 'OPER';
alter table sys_audit_log add column if not exists module varchar(64);
alter table sys_audit_log add column if not exists action varchar(64);
alter table sys_audit_log add column if not exists request_method varchar(8);
alter table sys_audit_log add column if not exists request_uri varchar(255);
alter table sys_audit_log add column if not exists http_status integer;
alter table sys_audit_log add column if not exists duration_ms integer;
alter table sys_audit_log add column if not exists error_code varchar(32);
alter table sys_audit_log add column if not exists error_msg varchar(512);
alter table sys_audit_log add column if not exists trace_id varchar(64);
alter table sys_audit_log add column if not exists extra jsonb;

comment on column sys_audit_log.category is 'AUTH=认证事件，OPER=业务操作';
comment on column sys_audit_log.extra is '结构化上下文，形如 {"before":{...},"after":{...}}';

create index if not exists ix_sys_audit_log_category_time on sys_audit_log (category, created_time desc);
create index if not exists ix_sys_audit_log_trace on sys_audit_log (trace_id);
create index if not exists ix_sys_audit_log_uri on sys_audit_log (request_uri);

insert into sys_permission (code, name, type)
select v.code, v.name, 'API'
from (values ('system:audit:list', '审计日志-查询')) as v(code, name)
where not exists (select 1 from sys_permission p where p.code = v.code);

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN'
  and p.code = 'system:audit:list'
  and not exists (select 1
                  from sys_role_permission x
                  where x.role_id = r.id
                    and x.permission_id = p.id);

-- 只追加：审计行不允许被应用账号改写或删除（角色不存在时跳过，便于本地库）
do $$
begin
    if exists (select 1 from pg_roles where rolname = 'approval_app') then
        execute 'revoke update, delete on sys_audit_log from approval_app';
    end if;
end $$;
