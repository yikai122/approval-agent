-- 路由唯一索引与软删语义对齐：软删后的路由允许复用
drop index if exists uq_sys_permission_route;
create unique index uq_sys_permission_route
    on sys_permission (route_path)
    where route_path is not null and is_deleted = false;
