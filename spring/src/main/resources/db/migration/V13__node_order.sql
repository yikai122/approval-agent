-- 节点实例增加显式顺序，避免依赖编码排序
alter table work_effort_node add column node_order integer not null default 0;

-- 历史迁移数据：STEP_1 / STEP_2 取数字作为顺序
update work_effort_node
   set node_order = (substring(node_code from '[0-9]+'))::integer
 where node_code ~ '[0-9]+';
