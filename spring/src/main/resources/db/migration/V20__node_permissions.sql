-- V20：节点管理权限码。
--
-- 节点库从“迁移脚本维护”升级为“管理员在界面维护”，需要独立的权限码。
-- 只授予 ADMIN；节点配置属于审批配置面，不随普通审批权限下发。

insert into sys_permission (code, name, type)
select v.code, v.name, 'API'
from (values ('workflow:node:list', '节点库-查询'),
             ('workflow:node:create', '节点库-新增'),
             ('workflow:node:update', '节点库-修改'),
             ('workflow:node:delete', '节点库-删除')) as v(code, name)
where not exists (select 1 from sys_permission p where p.code = v.code);

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN'
  and p.code in ('workflow:node:list', 'workflow:node:create',
                 'workflow:node:update', 'workflow:node:delete')
  and not exists (select 1
                  from sys_role_permission x
                  where x.role_id = r.id
                    and x.permission_id = p.id);
