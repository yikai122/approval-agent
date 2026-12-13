-- V22：组织种子与角色调整。
--
-- 1. 部门支持两级：sys_dept.parent_id
-- 2. 新增 MANAGER / FINANCE / STAFF 角色
-- 3. 原 USER 角色迁移到 STAFF 后删除
-- 4. 内置 6 个部门（总经办为一级，其余挂在总经办下）

-- ---------------------------------------------------------------------------
-- 1. 部门层级
-- ---------------------------------------------------------------------------
alter table sys_dept add column parent_id bigint;

alter table sys_dept
    add constraint fk_sys_dept_parent_id foreign key (parent_id) references sys_dept (id);
alter table sys_dept
    add constraint ck_sys_dept_parent_not_self check (parent_id is null or parent_id <> id);

create index ix_sys_dept_parent on sys_dept (parent_id) where is_deleted = false;

comment on column sys_dept.parent_id is '上级部门；为空表示一级部门。审批人解析不向上递归';

-- ---------------------------------------------------------------------------
-- 2. 新角色
-- ---------------------------------------------------------------------------
insert into sys_role (code, name, description)
select v.code, v.name, '审批角色'
from (values ('MANAGER', '部门主管'),
             ('FINANCE', '财务人员'),
             ('STAFF', '普通员工')) as v(code, name)
where not exists (select 1 from sys_role r where r.code = v.code);

insert into sys_role_permission (role_id, permission_id)
select r.id, p.id
from sys_role r
         cross join sys_permission p
where ((r.code = 'MANAGER' and p.code in ('order:view', 'order:approve', 'workflow:list'))
    or (r.code = 'FINANCE' and p.code in ('order:view', 'order:approve', 'workflow:list'))
    or (r.code = 'STAFF' and p.code in ('order:create', 'order:view')))
  and not exists (select 1
                  from sys_role_permission x
                  where x.role_id = r.id
                    and x.permission_id = p.id);

-- ---------------------------------------------------------------------------
-- 3. USER → STAFF（先删重复绑定，再迁移）
-- ---------------------------------------------------------------------------
delete
from sys_user_role ur
where ur.role_id = (select id from sys_role where code = 'USER')
  and exists (select 1
              from sys_user_role x
              where x.user_id = ur.user_id
                and x.role_id = (select id from sys_role where code = 'STAFF'));

update sys_user_role ur
set role_id = (select id from sys_role where code = 'STAFF')
where ur.role_id = (select id from sys_role where code = 'USER');

delete from sys_role_permission where role_id = (select id from sys_role where code = 'USER');
delete from sys_role where code = 'USER';

-- ---------------------------------------------------------------------------
-- 4. 内置部门（两级）
-- ---------------------------------------------------------------------------
insert into sys_dept (code, name, description, "order", parent_id)
select v.code, v.name, v.description, v.order_no, null
from (values ('HQ', '总经办', '公司级审批与跨部门协调', 0),
             ('PROC', '采购部', '采购申请与供应商对接', 1),
             ('FIN', '财务部', '预算、报销与付款审核', 2),
             ('IT', '信息部', '系统与办公设备采购需求', 3),
             ('ADM', '行政部', '办公用品、差旅与行政费用', 4),
             ('LEG', '法务部', '合同与合规审查', 5)) as v(code, name, description, order_no)
where not exists (select 1 from sys_dept d where d.code = v.code);

update sys_dept
set parent_id = (select id from sys_dept where code = 'HQ')
where code in ('PROC', 'FIN', 'IT', 'ADM', 'LEG')
  and parent_id is null;

comment on table sys_dept is '部门；parent_id 支持两级，manager_id 是审批人解析的默认来源';
