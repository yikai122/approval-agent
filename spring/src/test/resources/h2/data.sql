insert into sys_role (code, name, description)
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
       ('order:create', '审批单-提交', 'API'),
       ('order:view', '审批单-查看', 'API'),
       ('order:approve', '审批单-审批', 'API');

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
                 'order:create', 'order:view', 'order:approve');

-- 内置流程模板（H2 测试）
insert into workflow_package (code, name, order_type, status, description)
values ('PURCHASE_DEFAULT', '采购申请流程', 'PURCHASE', 0, 'seed'),
       ('EXPENSE_DEFAULT', '费用报销流程', 'EXPENSE_REIMBURSEMENT', 0, 'seed');

insert into workflow_process (flow_id, version_no, status, start_node_code, definition_snapshot, published_at)
select id, 1, 'PUBLISHED', 'SUBMIT', '{}', now() from workflow_package;

insert into workflow_activity (flow_version_id, node_code, node_type, name, "order", config)
select p.id, 'SUBMIT', 'SUBMIT', '提交', 1, '{}' from workflow_process p
union all
select p.id, 'DEPT_MANAGER', 'MANUAL_APPROVAL', '部门主管', 2, '{}' from workflow_process p
union all
select p.id, 'ADMIN', 'MANUAL_APPROVAL', '系统管理员', 3, '{}' from workflow_process p
union all
select p.id, 'END', 'END', '结束', 4, '{}' from workflow_process p;

insert into workflow_participant (flow_version_id, node_definition_id, rule_type, source_id, priority, status)
select a.flow_version_id, a.id, 'DEPT', null, 0, 0
from workflow_activity a where a.node_code = 'DEPT_MANAGER'
union all
select a.flow_version_id, a.id, 'ROLE', r.id, 0, 0
from workflow_activity a cross join sys_role r
where a.node_code = 'ADMIN' and r.code = 'ADMIN';
