insert into sys_role (code, name, remark)
values ('ADMIN', '系统管理员', '内置角色'),
       ('USER', '普通用户', '内置角色');

insert into sys_permission (code, name, type)
values ('system:user:list', '用户-查询', 'API'),
       ('system:user:create', '用户-新增', 'API'),
       ('system:user:update', '用户-修改', 'API'),
       ('system:user:delete', '用户-删除', 'API'),
       ('system:role:list', '角色-查询', 'API'),
       ('system:role:create', '角色-新增', 'API'),
       ('system:role:update', '角色-修改', 'API'),
       ('system:role:delete', '角色-删除', 'API'),
       ('system:dept:list', '部门-查询', 'API'),
       ('system:dept:create', '部门-新增', 'API'),
       ('system:dept:update', '部门-修改', 'API'),
       ('system:dept:delete', '部门-删除', 'API'),
       ('approval:create', '审批单-提交', 'API'),
       ('approval:view', '审批单-查看', 'API'),
       ('approval:approve', '审批单-审批', 'API');

insert into sys_role_permissions (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN';

insert into sys_role_permissions (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'USER'
  and p.code in ('system:user:list', 'system:role:list',
                 'approval:create', 'approval:view', 'approval:approve');
