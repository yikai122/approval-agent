-- 列名、约束名与注释全库对齐 docs/external/dbdd.md 2.3
-- 只改标识符和注释：不加列、不改类型、不动数据。
-- 说明：V9 已把 order_header.request_type 改成 order_type，但 workflow_package 上的同名概念没跟上，
-- 这里一起收口；sys_role / sys_dept 的 remark、sort_no 是全库最后的两个孤例。

-- 1. 备注统一 description
alter table sys_role rename column remark to description;
alter table sys_dept rename column remark to description;

-- 2. 展示排序统一 order，与 workflow_activity."order" 保持一致
alter table sys_dept rename column sort_no to "order";

-- 3. 单据类型统一 order_type
alter table workflow_package rename column request_type to order_type;

-- 4. 检查约束名跟随列名：ck_<table>_<column>
do
$$
    declare
        item record;
    begin
        for item in select *
                    from (values ('workflow_package', 'ck_workflow_package_request_type', 'ck_workflow_package_order_type'),
                                 ('order_header', 'ck_order_header_type', 'ck_order_header_order_type'),
                                 ('workflow_activity', 'ck_workflow_activity_type', 'ck_workflow_activity_node_type'),
                                 ('workflow_participant', 'ck_workflow_participant_type', 'ck_workflow_participant_rule_type')
                         ) as t(tbl, old_name, new_name)
            loop
                if exists (select 1
                             from pg_constraint c
                            where c.conrelid = to_regclass(item.tbl)
                              and c.conname = item.old_name) then
                    execute format('alter table %I rename constraint %I to %I',
                                   item.tbl, item.old_name, item.new_name);
                end if;
            end loop;
    end
$$;

-- 5. 外键统一 fk_<table>_<field>：V3/V4/V6 里内联定义的 references 一直是默认名 <table>_<column>_fkey
do
$$
    declare
        item   record;
        target text;
    begin
        for item in
            select c.conname,
                   (select relname from pg_class where oid = c.conrelid)                          as tbl,
                   (select string_agg(a.attname, '_' order by k.ord)
                      from unnest(c.conkey) with ordinality as k(attnum, ord)
                               join pg_attribute a
                                    on a.attrelid = c.conrelid and a.attnum = k.attnum)       as fields
              from pg_constraint c
             where c.contype = 'f'
               and c.connamespace = 'public'::regnamespace
               and left(c.conname, 3) <> 'fk_'
            loop
                target := left('fk_' || item.tbl || '_' || item.fields, 63);
                if not exists (select 1
                                 from pg_constraint
                                where connamespace = 'public'::regnamespace
                                  and conname = target) then
                    execute format('alter table %I rename constraint %I to %I',
                                   item.tbl, item.conname, target);
                end if;
            end loop;
    end
$$;

-- 6. 索引名里的历史列名：uq_work_effort_request 唯一的是 order_id
do
$$
    begin
        if to_regclass('public.uq_work_effort_request') is not null
            and to_regclass('public.uq_work_effort_order') is null then
            alter index uq_work_effort_request rename to uq_work_effort_order;
        end if;
    end
$$;

-- 7. 三个并存的单据/流程状态补注释，避免把审批结论和单据生命周期混用
comment on column order_header.status is '审批结论：PENDING / APPROVED / REJECTED / WITHDRAWN';
comment on column order_header.document_status is '单据生命周期：SUBMITTED / RETURNED / CLOSED';
comment on column work_effort.current_state is '流程实例运行态，收尾时与 order_header.status 保持一致';
