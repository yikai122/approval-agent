-- 列级命名对齐 ERP 实体语义
-- 表名已在 V8 切换；这里把 request/revision/line 等历史列名统一

alter table order_header rename column request_no to order_no;
alter table order_header rename column request_type to order_type;
alter table order_header rename column current_revision_id to current_change_id;
alter table order_header rename column applicant_user_id to applicant_id;
alter table order_header rename column department_name to dept_name;

alter table order_header_change rename column request_id to order_id;
alter table order_header_change rename column revision_no to change_no;
alter table order_header_change rename column applicant_dept_id to dept_id;

alter table order_item rename column request_revision_id to change_id;
alter table order_item rename column line_no to seq_no;

alter table work_effort rename column request_id to order_id;
alter table work_effort rename column current_request_revision_id to current_change_id;

alter table work_effort_node rename column request_revision_id to change_id;
alter table work_effort_party_assignment rename column request_revision_id to change_id;
alter table work_effort_status rename column request_revision_id to change_id;

-- 约束名跟着列名调整
do
$$
    declare
        item record;
    begin
        for item in select conname, conrelid::regclass::text as tbl
                      from pg_constraint
                      where connamespace = 'public'::regnamespace
                        and conname like '%request_revision_id%'
            loop
                execute format('alter table %s rename constraint %I to %I',
                               item.tbl, item.conname, replace(item.conname, 'request_revision_id', 'change_id'));
            end loop;

        for item in select conname, conrelid::regclass::text as tbl
                      from pg_constraint
                      where connamespace = 'public'::regnamespace
                        and conname like '%request_id%'
            loop
                execute format('alter table %s rename constraint %I to %I',
                               item.tbl, item.conname, replace(item.conname, 'request_id', 'order_id'));
            end loop;

        for item in select conname, conrelid::regclass::text as tbl
                      from pg_constraint
                      where connamespace = 'public'::regnamespace
                        and conname like '%line_no%'
            loop
                execute format('alter table %s rename constraint %I to %I',
                               item.tbl, item.conname, replace(item.conname, 'line_no', 'seq_no'));
            end loop;
    end
$$;

-- 索引名调整
alter index if exists uq_order_item_line_no rename to uq_order_item_seq_no;
alter index if exists ix_order_header_change_request_submitted
    rename to ix_order_header_change_order_submitted;

-- 权限码统一为 order:*
update sys_permission set code = replace(code, 'approval:', 'order:') where code like 'approval:%';
