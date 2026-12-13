-- V23：重建两条内置流程，改为引用节点库。
--
-- 旧 V12 种子把节点写在 workflow_activity 上（MANUAL_APPROVAL），没有 node_id；
-- 新版解析只认 node_type = NODE 且 node_id 非空的活动。
-- 本次彻底重建：清空在途实例与旧定义，再按节点库模型写入。

-- ---------------------------------------------------------------------------
-- 1. 清空在途实例（先子后父）与旧定义
-- ---------------------------------------------------------------------------
delete from work_effort_status;
delete from work_effort_party_assignment;
delete from work_effort_node;
delete from work_effort;

delete from workflow_transition;
delete from workflow_activity;
delete from workflow_process;
delete from workflow_package;

-- ---------------------------------------------------------------------------
-- 2. 节点库种子
-- ---------------------------------------------------------------------------
insert into workflow_node (code, name, executor_type, description, config, status)
select v.code, v.name, 'MANUAL', v.description, '{}'::jsonb, 0
from (values ('DEPT_MANAGER_APPROVAL', '部门主管审批', '取申请人所在部门的主管'),
             ('FINANCE_APPROVAL', '财务审批', '财务角色审批'),
             ('ADMIN_APPROVAL', '管理员审批', 'ADMIN 角色审批')) as v(code, name, description)
where not exists (select 1 from workflow_node n where n.code = v.code);

insert into workflow_node_participant (node_id, rule_type, source_id, dept_scope,
                                       allow_self_approval, priority, status)
select n.id, 'DEPT', null, 'MANAGER', false, 0, 0
from workflow_node n
where n.code = 'DEPT_MANAGER_APPROVAL'
union all
select n.id, 'ROLE', r.id, 'MANAGER', false, 0, 0
from workflow_node n
         cross join sys_role r
where n.code = 'FINANCE_APPROVAL'
  and r.code = 'FINANCE'
union all
select n.id, 'ROLE', r.id, 'MANAGER', false, 0, 0
from workflow_node n
         cross join sys_role r
where n.code = 'ADMIN_APPROVAL'
  and r.code = 'ADMIN';

-- ---------------------------------------------------------------------------
-- 3. 重建两条流程：SUBMIT → 部门主管 → 财务审批 → END
-- ---------------------------------------------------------------------------
do
$$
    declare
        pkg_id        bigint;
        ver_id        bigint;
        submit_id     bigint;
        mgr_activity  bigint;
        fin_activity  bigint;
        end_id        bigint;
        mgr_node      bigint;
        fin_node      bigint;
        type_code     text;
        pkg_code      text;
        pkg_name      text;
    begin
        select id into mgr_node from workflow_node where code = 'DEPT_MANAGER_APPROVAL';
        select id into fin_node from workflow_node where code = 'FINANCE_APPROVAL';

        for type_code, pkg_code, pkg_name in
            select * from (values ('PURCHASE', 'PURCHASE_DEFAULT', '采购申请流程'),
                                  ('EXPENSE_REIMBURSEMENT', 'EXPENSE_DEFAULT', '费用报销流程')) v(t, c, n)
            loop
                insert into workflow_package (code, name, order_type, status, description)
                values (pkg_code, pkg_name, type_code, 0, '内置流程：部门主管 → 财务审批')
                returning id into pkg_id;

                insert into workflow_process (flow_id, version_no, status, start_node_code,
                                              definition_snapshot, published_at)
                values (pkg_id, 1, 'PUBLISHED', 'SUBMIT',
                        jsonb_build_object('source', 'seed', 'flowCode', pkg_code), now())
                returning id into ver_id;

                insert into workflow_activity (flow_version_id, node_id, node_code, node_type, name, "order", config)
                values (ver_id, null, 'SUBMIT', 'SUBMIT', '提交', 1, '{}'::jsonb)
                returning id into submit_id;

                insert into workflow_activity (flow_version_id, node_id, node_code, node_type, name, "order", config)
                values (ver_id, mgr_node, 'DEPT_MANAGER', 'NODE', '部门主管', 2, '{}'::jsonb)
                returning id into mgr_activity;

                insert into workflow_activity (flow_version_id, node_id, node_code, node_type, name, "order", config)
                values (ver_id, fin_node, 'FINANCE', 'NODE', '财务审批', 3, '{}'::jsonb)
                returning id into fin_activity;

                insert into workflow_activity (flow_version_id, node_id, node_code, node_type, name, "order", config)
                values (ver_id, null, 'END', 'END', '结束', 4, '{}'::jsonb)
                returning id into end_id;

                insert into workflow_transition (flow_version_id, from_node_id, to_node_id,
                                                 condition_type, priority)
                values (ver_id, submit_id, mgr_activity, 'ALWAYS', 0),
                       (ver_id, mgr_activity, fin_activity, 'ALWAYS', 0),
                       (ver_id, fin_activity, end_id, 'ALWAYS', 0);
            end loop;
    end
$$;
