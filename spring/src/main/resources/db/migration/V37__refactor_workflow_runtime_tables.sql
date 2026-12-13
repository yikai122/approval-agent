-- V37 workflow 运行态改名 + 与单据解耦
alter table work_effort rename to workflow_instance;
alter table work_effort_node rename to workflow_node_instance;
alter table work_effort_party_assignment rename to workflow_task;
alter table work_effort_status rename to workflow_action;

do $$
declare
    pairs text[][] := array[
        ['work_effort_party_assignment', 'workflow_task'],
        ['work_effort_node', 'workflow_node_instance'],
        ['work_effort_status', 'workflow_action'],
        ['work_effort', 'workflow_instance']
    ];
    i integer;
    r record;
begin
    for i in 1..array_length(pairs, 1) loop
        for r in
            select conname from pg_constraint c
            join pg_class t on t.oid = c.conrelid
            where t.relname = pairs[i][2] and conname like '%' || pairs[i][1] || '%'
        loop
            execute format('alter table %I rename constraint %I to %I',
                           pairs[i][2], r.conname, replace(r.conname, pairs[i][1], pairs[i][2]));
        end loop;
        for r in
            select idx.relname from pg_class idx
            join pg_index ix on ix.indexrelid = idx.oid
            join pg_class t on t.oid = ix.indrelid
            where t.relname = pairs[i][2] and idx.relname like '%' || pairs[i][1] || '%'
        loop
            execute format('alter index %I rename to %I',
                           r.relname, replace(r.relname, pairs[i][1], pairs[i][2]));
        end loop;
    end loop;
end $$;

-- 实例：用业务键替代单据外键
alter table workflow_instance add column business_type varchar(32);
alter table workflow_instance add column business_id bigint;
alter table workflow_instance add column business_version bigint;

update workflow_instance i
set business_type = 'PO',
    business_id = i.order_id,
    business_version = coalesce(
        (select r.revision_no from order_po_revision r where r.id = i.current_change_id), 1)
where i.order_id in (select id from order_po_header);

update workflow_instance i
set business_type = 'EXP',
    business_id = i.order_id,
    business_version = coalesce(
        (select r.revision_no from order_exp_revision r where r.id = i.current_change_id), 1)
where i.order_id in (select id from order_exp_header);

update workflow_instance
set business_type = coalesce(business_type, 'UNKNOWN'),
    business_id = coalesce(business_id, 0),
    business_version = coalesce(business_version, 1);

alter table workflow_instance alter column business_type set not null;
alter table workflow_instance alter column business_id set not null;
alter table workflow_instance alter column business_version set not null;
create index ix_workflow_instance_business on workflow_instance (business_type, business_id);

alter table workflow_instance drop column order_id;
alter table workflow_instance drop column current_change_id;

-- 节点实例：change_id → business_version
alter table workflow_node_instance add column business_version bigint;
update workflow_node_instance n
set business_version = coalesce(
    (select r.revision_no from order_po_revision r where r.id = n.change_id),
    (select r.revision_no from order_exp_revision r where r.id = n.change_id),
    1);
alter table workflow_node_instance alter column business_version set not null;
alter table workflow_node_instance drop column change_id;

-- 任务：change_id → business_version，补 due_at
alter table workflow_task add column business_version bigint;
alter table workflow_task add column due_at timestamptz;
update workflow_task t
set business_version = coalesce(
    (select r.revision_no from order_po_revision r where r.id = t.change_id),
    (select r.revision_no from order_exp_revision r where r.id = t.change_id),
    1);
alter table workflow_task alter column business_version set not null;
alter table workflow_task drop column change_id;

-- 操作流水：change_id → business_version，补 reason_code
alter table workflow_action add column business_version bigint;
alter table workflow_action add column reason_code varchar(32);
update workflow_action a
set business_version = coalesce(
    (select r.revision_no from order_po_revision r where r.id = a.change_id),
    (select r.revision_no from order_exp_revision r where r.id = a.change_id),
    1);
alter table workflow_action alter column business_version set not null;
alter table workflow_action drop column change_id;
