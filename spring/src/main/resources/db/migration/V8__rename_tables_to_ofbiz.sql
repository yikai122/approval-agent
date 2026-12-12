-- 表名复用 OFBiz 实体名
-- 字段保持本项目裁剪后的结构，主键仍为 id + uuid + 公共审计字段。

do
$$
    declare
        pair    record;
        item    record;
        pairs   text[][] := array[
            ['approval_request_revision', 'order_header_change'],
            ['approval_request_line', 'order_item'],
            ['approval_request', 'order_header'],
            ['approval_flow_version', 'workflow_process'],
            ['approval_flow', 'workflow_package'],
            ['approval_node_definition', 'workflow_activity'],
            ['approval_node_instance', 'work_effort_node'],
            ['approval_transition_definition', 'workflow_transition'],
            ['approval_assignee_rule', 'workflow_participant'],
            ['approval_instance', 'work_effort'],
            ['approval_task', 'work_effort_party_assignment'],
            ['approval_action_record', 'work_effort_status']
            ];
    begin
        for i in 1..array_length(pairs, 1)
            loop
                execute format('alter table %I rename to %I', pairs[i][1], pairs[i][2]);
            end loop;

        for i in 1..array_length(pairs, 1)
            loop
                for item in select c.relname
                               from pg_class c
                                        join pg_namespace n on n.oid = c.relnamespace
                               where n.nspname = 'public'
                                 and c.relkind = 'i'
                                 and c.relname like '%' || pairs[i][1] || '%'
                    loop
                        execute format('alter index %I rename to %I',
                                       item.relname,
                                       replace(item.relname, pairs[i][1], pairs[i][2]));
                    end loop;

                for item in select conname
                               from pg_constraint
                               where connamespace = 'public'::regnamespace
                                 and conname like '%' || pairs[i][1] || '%'
                    loop
                        execute format('alter table %I rename constraint %I to %I',
                                       pairs[i][2],
                                       item.conname,
                                       replace(item.conname, pairs[i][1], pairs[i][2]));
                    end loop;
            end loop;
    end
$$;
