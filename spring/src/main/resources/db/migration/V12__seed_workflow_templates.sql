-- 内置流程模板：采购申请、费用报销
-- 节点：SUBMIT → DEPT_MANAGER → ADMIN → END
-- 审批人规则：部门主管按部门负责人解析，管理员按 ADMIN 角色解析

insert into sys_permission (code, name, type)
values ('workflow:list', '流程模板-查看', 'API'),
       ('workflow:update', '流程模板-修改', 'API');

insert into sys_role_permissions (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where r.code = 'ADMIN'
  and p.code in ('workflow:list', 'workflow:update')
  and not exists (select 1 from sys_role_permissions x
                  where x.role_id = r.id and x.permission_id = p.id);

do
$$
    declare
        pkg_id        bigint;
        ver_id        bigint;
        submit_id     bigint;
        mgr_id        bigint;
        admin_node_id bigint;
        end_id        bigint;
        admin_role_id bigint;
        type_code     text;
        pkg_code      text;
        pkg_name      text;
    begin
        select id into admin_role_id from sys_role where code = 'ADMIN';

        for type_code, pkg_code, pkg_name in
            select * from (values ('PURCHASE', 'PURCHASE_DEFAULT', '采购申请流程'),
                                  ('EXPENSE_REIMBURSEMENT', 'EXPENSE_DEFAULT', '费用报销流程')) v(t, c, n)
            loop
                insert into workflow_package (code, name, request_type, status, description)
                values (pkg_code, pkg_name, type_code, 0, '内置流程：部门主管 → 系统管理员')
                returning id into pkg_id;

                insert into workflow_process (flow_id, version_no, status, start_node_code,
                                              definition_snapshot, published_at)
                values (pkg_id, 1, 'PUBLISHED', 'SUBMIT',
                        jsonb_build_object('source', 'seed', 'flowCode', pkg_code), now())
                returning id into ver_id;

                insert into workflow_activity (flow_version_id, node_code, node_type, name, "order", config)
                values (ver_id, 'SUBMIT', 'SUBMIT', '提交', 1, '{}'::jsonb)
                returning id into submit_id;

                insert into workflow_activity (flow_version_id, node_code, node_type, name, "order", config)
                values (ver_id, 'DEPT_MANAGER', 'MANUAL_APPROVAL', '部门主管', 2, '{}'::jsonb)
                returning id into mgr_id;

                insert into workflow_activity (flow_version_id, node_code, node_type, name, "order", config)
                values (ver_id, 'ADMIN', 'MANUAL_APPROVAL', '系统管理员', 3, '{}'::jsonb)
                returning id into admin_node_id;

                insert into workflow_activity (flow_version_id, node_code, node_type, name, "order", config)
                values (ver_id, 'END', 'END', '结束', 4, '{}'::jsonb)
                returning id into end_id;

                insert into workflow_transition (flow_version_id, from_node_id, to_node_id,
                                                 condition_type, priority)
                values (ver_id, submit_id, mgr_id, 'ALWAYS', 0),
                       (ver_id, mgr_id, admin_node_id, 'ALWAYS', 0),
                       (ver_id, admin_node_id, end_id, 'ALWAYS', 0);

                insert into workflow_participant (flow_version_id, node_definition_id, rule_type,
                                                  source_id, priority, status)
                values (ver_id, mgr_id, 'DEPT', null, 0, 0),
                       (ver_id, admin_node_id, 'ROLE', admin_role_id, 0, 0);
            end loop;
    end
$$;
