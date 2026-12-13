-- V31：修正审计类别与结果取值（只改数据，不改结构）
-- 1) V24 之前的已有行统一回填为 OPER，导致 category=AUTH 过滤漏掉登录/登出/会话/改密；
-- 2) 历史上踢线在“仅吊销库内记录”时写过 REVOKED_ONLY，统一收敛为 SUCCESS/FAILED/SKIPPED 口径。
update sys_audit_log
set category = 'AUTH'
where category <> 'AUTH'
  and (event_type like 'LOGIN%'
    or event_type like 'LOGOUT%'
    or event_type like 'SESSION%'
    or event_type like 'PASSWORD_%');

update sys_audit_log
set result = 'SKIPPED'
where result = 'REVOKED_ONLY';

-- 3) 导出权限：审计 / 登录日志各一个，先只授予 ADMIN。
insert into sys_permission (code, name, type, module, sort)
select v.code, v.name, 'BUTTON', v.module, v.sort
from (values ('system:auditlog:export', '审计日志-导出', '审计日志', 2),
             ('system:loginlog:export', '登录日志-导出', '登录日志', 2)) as v(code, name, module, sort)
where not exists (select 1 from sys_permission p where p.code = v.code);

update sys_permission p
set parent_id = m.id
from sys_permission m
where m.type = 'MENU'
  and ((p.code = 'system:auditlog:export' and m.route_path = '/system/audit-logs')
    or (p.code = 'system:loginlog:export' and m.route_path = '/system/login-logs'));

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN'
  and p.code in ('system:auditlog:export', 'system:loginlog:export')
  and not exists (select 1
                  from sys_role_permission x
                  where x.role_id = r.id
                    and x.permission_id = p.id);
