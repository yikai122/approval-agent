-- V18：把业务身份写成自然键唯一索引，作为数据库层防重复的最后一道防线。
--
-- 原则：
-- 1. `uuid` / `id` 只承担物理身份，不承担防重；防重靠自然键。
-- 2. 唯一索引拦住"并发/重试产生的重复写入"。命中冲突时，service 层应查回既有记录
--    并幂等返回，而不是抛 500——这一语义在接口契约里另行约定。
-- 3. 只增不改：本文件不修改 V1–V17。
-- 4. 下面的回填语句只处理历史上已经产生的重复；正常数据下为空操作。

-- ---------------------------------------------------------------------------
-- 1. work_effort_node：同一实例、同一节点、同一轮次只能执行一次
--
-- 键用 node_code 而不是 node_definition_id：后者在 V6 建表时可空，
-- 而 PostgreSQL 的唯一索引把多个 NULL 视为互不相等，用它防不住重复。
-- ---------------------------------------------------------------------------
update work_effort_node n
set is_deleted   = true,
    deleted_time = now()
where n.is_deleted = false
  and exists (select 1
              from work_effort_node k
              where k.instance_id = n.instance_id
                and k.node_code = n.node_code
                and k.round_no = n.round_no
                and k.is_deleted = false
                and k.id < n.id);

-- 指针回正：current_node_instance_id 若指向刚被软删的重复节点，改指保留行（id 最小者）
update work_effort e
set current_node_instance_id = keep.id
from work_effort_node d
         join work_effort_node keep
              on keep.instance_id = d.instance_id
                  and keep.node_code = d.node_code
                  and keep.round_no = d.round_no
                  and keep.is_deleted = false
where e.current_node_instance_id = d.id
  and d.is_deleted = true;

create unique index uq_work_effort_node_instance_code_round
    on work_effort_node (instance_id, node_code, round_no)
    where is_deleted = false;

comment on index uq_work_effort_node_instance_code_round is
    '节点实例自然键：同一实例、同一节点、同一轮次只能执行一次；并发或重试命中冲突时查回既有节点';

-- ---------------------------------------------------------------------------
-- 2. workflow_transition：同一来源节点、同一目标节点、同一条件只能配置一条流转
-- 重复流转会让路由结果不确定，属于静默错误，必须由数据库拦截。
-- ---------------------------------------------------------------------------
delete from workflow_transition t
where t.is_deleted = false
  and exists (select 1
              from workflow_transition k
              where k.from_node_id = t.from_node_id
                and k.to_node_id = t.to_node_id
                and k.condition_type = t.condition_type
                and k.is_deleted = false
                and k.id < t.id);

create unique index uq_workflow_transition_edge
    on workflow_transition (from_node_id, to_node_id, condition_type)
    where is_deleted = false;

comment on index uq_workflow_transition_edge is
    '流转自然键：同一来源节点的同一目标与条件只能配置一次，避免路由歧义';

-- ---------------------------------------------------------------------------
-- 3. workflow_participant：同一节点、同一规则类型、同一来源只能配置一条
--
-- source_id 可为 NULL（例如 DEPT 规则取申请人所在部门），
-- 所以用 coalesce(source_id, 0) 归一后再比较，否则多个 NULL 重复规则拦不住。
-- 依赖 source_id 为自增主键，0 不会与任何真实 ID 冲突。
-- ---------------------------------------------------------------------------
delete from workflow_participant p
where p.is_deleted = false
  and exists (select 1
              from workflow_participant k
              where k.node_definition_id = p.node_definition_id
                and k.rule_type = p.rule_type
                and coalesce(k.source_id, 0) = coalesce(p.source_id, 0)
                and k.is_deleted = false
                and k.id < p.id);

create unique index uq_workflow_participant_node_rule_source
    on workflow_participant (node_definition_id, rule_type, coalesce(source_id, 0))
    where is_deleted = false;

comment on index uq_workflow_participant_node_rule_source is
    '审批人规则自然键：同一节点、同一规则类型、同一来源只能配置一次；NULL 来源按 0 归一';
