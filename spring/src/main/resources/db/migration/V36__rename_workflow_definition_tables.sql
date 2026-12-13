-- V36 workflow 定义层改名：语义与目标结构对齐
alter table workflow_package rename to workflow_definition;
alter table workflow_process rename to workflow_version;
alter table workflow_activity rename to workflow_version_node;
alter table workflow_node rename to workflow_node_template;
alter table workflow_node_participant rename to workflow_node_rule;

-- 索引与约束名跟随表名（PostgreSQL 重命名表不会自动改这些名字）
do $$
declare
    pairs text[][] := array[
        ['workflow_package', 'workflow_definition'],
        ['workflow_process', 'workflow_version'],
        ['workflow_activity', 'workflow_version_node'],
        ['workflow_node', 'workflow_node_template'],
        ['workflow_node_participant', 'workflow_node_rule']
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
