-- V39 Agent 表改名：agent_*（integration 模块的 Agent 子域）
alter table approval_job rename to agent_job;
alter table approval_agent_node_round rename to agent_round;

do $$
declare
    pairs text[][] := array[
        ['approval_agent_node_round', 'agent_round'],
        ['approval_job', 'agent_job']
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
