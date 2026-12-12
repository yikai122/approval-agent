-- 关联表回退单数命名，索引前缀统一为 ix_/uq_
-- 背景：V7 曾把两张纯关联表统一成复数（sys_user_roles / sys_role_permissions），
-- 但全库其余表（order_*、work_effort*、workflow_*、sys_*）都是单数，
-- 复数标记只出现在这两张表上，不携带额外语义，反而让「表名单数」多出两个例外。
-- 本迁移只改标识符，不动列、不动数据。

-- 1. 表名回退单数
do
$$
    begin
        if to_regclass('public.sys_user_roles') is not null then
            alter table sys_user_roles rename to sys_user_role;
        end if;
        if to_regclass('public.sys_role_permissions') is not null then
            alter table sys_role_permissions rename to sys_role_permission;
        end if;
    end
$$;

-- 2. 外键名跟随表名（V7 里已改成 fk_sys_user_roles_* / fk_sys_role_permissions_*）
-- 主键约束名无需处理：V7 只改了表名，约束名一直是 sys_user_role_pkey / sys_role_permission_pkey。
do
$$
    declare
        item record;
    begin
        for item in select c.conname
                      from pg_constraint c
                     where c.conrelid = 'sys_user_role'::regclass
                       and c.conname like '%sys_user_roles%'
            loop
                execute format('alter table sys_user_role rename constraint %I to %I',
                               item.conname, replace(item.conname, 'sys_user_roles', 'sys_user_role'));
            end loop;

        for item in select c.conname
                      from pg_constraint c
                     where c.conrelid = 'sys_role_permission'::regclass
                       and c.conname like '%sys_role_permissions%'
            loop
                execute format('alter table sys_role_permission rename constraint %I to %I',
                               item.conname, replace(item.conname, 'sys_role_permissions', 'sys_role_permission'));
            end loop;
    end
$$;

-- 3. 索引前缀兜底：idx_* → ix_*，uk_* → uq_*
-- V3/V7 已清掉大部分历史前缀；这里覆盖仍在用旧前缀的库，已合规的不会再处理，目标名冲突时跳过。
do
$$
    declare
        item     record;
        new_name text;
    begin
        for item in select c.relname
                      from pg_class c
                               join pg_namespace n on n.oid = c.relnamespace
                     where n.nspname = 'public'
                       and c.relkind = 'i'
                       and left(c.relname, 4) in ('idx_', 'uk_')
            loop
                new_name := case
                                when left(item.relname, 4) = 'idx_' then 'ix_' || substring(item.relname from 5)
                                else 'uq_' || substring(item.relname from 4)
                    end;
                if to_regclass('public.' || quote_ident(new_name)) is null then
                    execute format('alter index %I rename to %I', item.relname, new_name);
                end if;
            end loop;
    end
$$;
