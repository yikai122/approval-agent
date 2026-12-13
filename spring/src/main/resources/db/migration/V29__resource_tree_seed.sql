-- V29：资源树种子、权限码统一命名与角色授权回填
--
-- 对应 docs/permission-design.md 7.3。
-- 1) 4 个旧权限码原地改名，sys_role_permission 按 permission_id 绑定，不重建；
-- 2) 新增 10 个管理类权限码；
-- 3) 插入 DIR / MENU 资源树，把扁平权限挂到对应菜单；
-- 4) ADMIN 绑定全部资源，业务角色绑定审批菜单。

-- ---------------------------------------------------------------------------
-- 1. 权限码改名（旧码 → 新码）
-- ---------------------------------------------------------------------------
update sys_permission set code = 'approval:order:create' where code = 'order:create';
update sys_permission set code = 'approval:order:view' where code = 'order:view';
update sys_permission set code = 'approval:order:approve' where code = 'order:approve';
update sys_permission set code = 'system:auditlog:list' where code = 'system:audit:list';

-- ---------------------------------------------------------------------------
-- 2. 新增 10 个管理类权限码
-- ---------------------------------------------------------------------------
insert into sys_permission (code, name, type, module, sort)
select v.code, v.name, v.type, v.module, v.sort
from (values ('system:permission:list', '菜单与权限-查询', 'API', '菜单与权限', 1),
             ('system:permission:create', '菜单与权限-新增', 'BUTTON', '菜单与权限', 2),
             ('system:permission:update', '菜单与权限-修改', 'BUTTON', '菜单与权限', 3),
             ('system:permission:delete', '菜单与权限-删除', 'BUTTON', '菜单与权限', 4),
             ('system:loginlog:list', '登录日志-查询', 'API', '登录日志', 1),
             ('system:session:list', '在线会话-查询', 'API', '在线会话', 1),
             ('system:session:kick', '在线会话-踢线', 'BUTTON', '在线会话', 2),
             ('system:user:unlock', '用户-解锁', 'BUTTON', '用户管理', 5),
             ('system:user:reset-password', '用户-重置密码', 'BUTTON', '用户管理', 6),
             ('system:user:reset-mfa', '用户-重置 MFA', 'BUTTON', '用户管理', 7)) as v(code, name, type, module, sort)
where not exists (select 1 from sys_permission p where p.code = v.code);

-- ---------------------------------------------------------------------------
-- 3. 资源树：DIR / MENU（code 为空，按 route_path 幂等）
-- ---------------------------------------------------------------------------
create unique index if not exists uq_sys_permission_route
    on sys_permission (route_path) where route_path is not null;

insert into sys_permission (name, type, icon, visible, status, sort, module)
select v.name, 'DIR', v.icon, true, 0, v.sort, v.module
from (values ('系统管理', 'Setting', 1, 'system'),
             ('审批管理', 'Document', 2, 'approval'),
             ('流程管理', 'Share', 3, 'workflow')) as v(name, icon, sort, module)
where not exists (select 1
                  from sys_permission p
                  where p.type = 'DIR'
                    and p.parent_id is null
                    and p.name = v.name);

insert into sys_permission (parent_id, name, type, route_path, component, icon, visible, status, sort, module)
select (select id from sys_permission where type = 'DIR' and parent_id is null and name = '系统管理'),
       v.name, 'MENU', v.route_path, v.component, v.icon, true, 0, v.sort, v.module
from (values ('用户管理', '/system/users', 'system/user/index', 'User', 1, 'system'),
             ('角色管理', '/system/roles', 'system/role/index', 'UserFilled', 2, 'system'),
             ('部门管理', '/system/depts', 'system/dept/index', 'OfficeBuilding', 3, 'system'),
             ('岗位管理', '/system/posts', 'system/post/index', 'Postcard', 4, 'system'),
             ('字典管理', '/system/dicts', 'system/dict/index', 'Collection', 5, 'system'),
             ('参数配置', '/system/configs', 'system/config/index', 'Tools', 6, 'system'),
             ('菜单与权限', '/system/permissions', 'system/permission/index', 'Menu', 7, 'system'),
             ('登录日志', '/system/login-logs', 'system/loginlog/index', 'Tickets', 8, 'system'),
             ('在线会话', '/system/sessions', 'system/session/index', 'Monitor', 9, 'system'),
             ('审计日志', '/system/audit-logs', 'system/auditlog/index', 'DocumentChecked', 10, 'system')) as v(name, route_path, component, icon, sort, module)
where not exists (select 1 from sys_permission p where p.route_path = v.route_path);

insert into sys_permission (parent_id, name, type, route_path, component, icon, visible, status, sort, module)
select (select id from sys_permission where type = 'DIR' and parent_id is null and name = '审批管理'),
       '我的单据', 'MENU', '/orders', 'order/index', 'Document', true, 0, 1, 'approval'
where not exists (select 1 from sys_permission p where p.route_path = '/orders');

insert into sys_permission (parent_id, name, type, route_path, component, icon, visible, status, sort, module)
select (select id from sys_permission where type = 'DIR' and parent_id is null and name = '流程管理'),
       v.name, 'MENU', v.route_path, v.component, v.icon, true, 0, v.sort, 'workflow'
from (values ('流程模板', '/workflows', 'workflow/index', 'Share', 1),
             ('节点库', '/workflow-nodes', 'workflow/node/index', 'Connection', 2)) as v(name, route_path, component, icon, sort)
where not exists (select 1 from sys_permission p where p.route_path = v.route_path);

-- ---------------------------------------------------------------------------
-- 4. 扁平权限挂到菜单下，并区分 API / BUTTON
-- ---------------------------------------------------------------------------
update sys_permission p
set parent_id = m.id,
    type      = case
                    when p.code like '%:list' or p.code like '%:view' or p.code like '%:approve' then 'API'
                    else 'BUTTON'
                end
from sys_permission m
where m.type = 'MENU'
  and p.code is not null
  and p.type in ('API', 'BUTTON')
  and ((p.code like 'system:user:%' and m.route_path = '/system/users')
    or (p.code like 'system:role:%' and m.route_path = '/system/roles')
    or (p.code like 'system:dept:%' and m.route_path = '/system/depts')
    or (p.code like 'system:post:%' and m.route_path = '/system/posts')
    or (p.code like 'system:dict:%' and m.route_path = '/system/dicts')
    or (p.code like 'system:config:%' and m.route_path = '/system/configs')
    or (p.code like 'system:permission:%' and m.route_path = '/system/permissions')
    or (p.code like 'system:loginlog:%' and m.route_path = '/system/login-logs')
    or (p.code like 'system:session:%' and m.route_path = '/system/sessions')
    or (p.code like 'system:auditlog:%' and m.route_path = '/system/audit-logs')
    or (p.code like 'workflow:node:%' and m.route_path = '/workflow-nodes')
    or (p.code = 'workflow:list' and m.route_path = '/workflows')
    or (p.code = 'workflow:update' and m.route_path = '/workflows')
    or (p.code like 'approval:order:%' and m.route_path = '/orders'));

update sys_permission set type = 'BUTTON' where code = 'workflow:update';

-- ---------------------------------------------------------------------------
-- 5. 授权回填
-- ---------------------------------------------------------------------------
-- ADMIN：全部资源
insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN'
  and p.is_deleted = false
  and not exists (select 1 from sys_role_permission x
                  where x.role_id = r.id and x.permission_id = p.id);

-- 业务角色：审批目录与“我的单据”菜单
insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code in ('MANAGER', 'FINANCE', 'STAFF')
  and p.is_deleted = false
  and p.type in ('DIR', 'MENU')
  and (p.name in ('审批管理', '我的单据')
    or p.route_path in ('/system/users', '/system/roles', '/system/depts'))
  and not exists (select 1 from sys_role_permission x
                  where x.role_id = r.id and x.permission_id = p.id);
