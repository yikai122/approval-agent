insert into sys_role (code, name, description)
values ('ADMIN', '系统管理员', '内置角色'),
       ('USER', '普通用户', '内置角色'),
       ('STAFF', '普通员工', '审批角色');

update sys_role set data_scope = 'ALL', built_in = true where code = 'ADMIN';
update sys_role set data_scope = 'SELF' where code = 'USER';
update sys_role set data_scope = 'SELF' where code = 'STAFF';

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
       ('approval:order:create', '审批单-提交', 'API'),
       ('approval:order:view', '审批单-查看', 'API'),
       ('approval:order:approve', '审批单-审批', 'API'),
       ('system:auditlog:list', '审计日志-查询', 'API'),
       ('system:auditlog:export', '审计日志-导出', 'BUTTON'),
       ('system:loginlog:export', '登录日志-导出', 'BUTTON');

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN';

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'USER'
  and p.code in ('system:user:list', 'system:role:list',
                 'approval:order:create', 'approval:order:view', 'approval:order:approve');

-- 内置流程模板（H2 测试）
insert into workflow_package (code, name, order_type, status, description)
values ('PURCHASE_DEFAULT', '采购申请流程', 'PURCHASE', 0, 'seed'),
       ('EXPENSE_DEFAULT', '费用报销流程', 'EXPENSE_REIMBURSEMENT', 0, 'seed');

insert into workflow_process (flow_id, version_no, status, start_node_code, definition_snapshot, published_at)
select id, 1, 'PUBLISHED', 'SUBMIT', '{}', now() from workflow_package;

-- 节点库（对齐 V19）
insert into workflow_node (code, name, executor_type, description, config, status)
values ('DEPT_MANAGER_APPROVAL', '部门主管审批', 'MANUAL', '部门主管审批', '{}', 0),
       ('ADMIN_APPROVAL', '管理员审批', 'MANUAL', '系统管理员审批', '{}', 0),
       ('FINANCE_APPROVAL', '财务审批', 'MANUAL', '财务审批', '{}', 0);

insert into workflow_node_participant (node_id, rule_type, source_id, dept_scope, allow_self_approval, priority, status)
select n.id, 'DEPT', null, 'MANAGER', false, 0, 0
from workflow_node n where n.code = 'DEPT_MANAGER_APPROVAL'
union all
select n.id, 'ROLE', r.id, 'MANAGER', false, 0, 0
from workflow_node n cross join sys_role r
where n.code = 'ADMIN_APPROVAL' and r.code = 'ADMIN';

insert into workflow_activity (flow_version_id, node_id, node_code, node_type, name, "order", config)
select p.id, null, 'SUBMIT', 'SUBMIT', '提交', 1, '{}' from workflow_process p
union all
select p.id, n.id, 'DEPT_MANAGER', 'NODE', '部门主管', 2, '{}'
from workflow_process p cross join workflow_node n where n.code = 'DEPT_MANAGER_APPROVAL'
union all
select p.id, n.id, 'ADMIN', 'NODE', '系统管理员', 3, '{}'
from workflow_process p cross join workflow_node n where n.code = 'ADMIN_APPROVAL'
union all
select p.id, null, 'END', 'END', '结束', 4, '{}' from workflow_process p;

-- 节点管理权限码（对齐 V20__node_permissions.sql）
insert into sys_permission (code, name, type)
values ('workflow:node:list', '节点库-查询', 'API'),
       ('workflow:node:create', '节点库-新增', 'API'),
       ('workflow:node:update', '节点库-修改', 'API'),
       ('workflow:node:delete', '节点库-删除', 'API');

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN'
  and p.code like 'workflow:node:%'
  and not exists (select 1
                  from sys_role_permission x
                  where x.role_id = r.id
                    and x.permission_id = p.id);
