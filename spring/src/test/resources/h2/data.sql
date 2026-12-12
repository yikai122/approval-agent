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
       ('system:role:delete', '角色-删除', 'API');

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN';
