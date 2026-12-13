-- V38 参考数据改名为 md_*（masterdata 模块）
alter table approval_ref_vendor rename to md_vendor;
alter table approval_ref_invoice rename to md_invoice;
alter table approval_ref_budget rename to md_budget;
alter table approval_ref_policy rename to md_policy;

do $$
declare
    pairs text[][] := array[
        ['approval_ref_vendor', 'md_vendor'],
        ['approval_ref_invoice', 'md_invoice'],
        ['approval_ref_budget', 'md_budget'],
        ['approval_ref_policy', 'md_policy']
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
