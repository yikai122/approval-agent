# ADR-0004 表结构与命名重构

| 项目 | 内容 |
|---|---|
| 状态 | 已采纳 |
| 日期 | 2026-12-13 |
| 执行 | V33–V40 迁移已编写，随应用启动由 Flyway 执行 |
| 相关 | [module-design.md](../module-design.md)、[design/table-refactor.md](../design/table-refactor.md) |

## 背景

旧表名来自两套遗留：OFBiz 风格的 `work_effort_*`、`workflow_process`，以及应用名风格的 `approval_ref_*`、`approval_job`。模块重构后，表名无法表达“表归哪个模块、是什么角色”，而且单据用单表 + `order_type` 判别、字段稀疏，agent 表还挂在 `approval_` 前缀下。

## 决策

1. **表前缀表达领域**：`identity`/`platform` 共用 `sys_`（系统平台数据），`order_*`、`workflow_*`、`md_*`、`agent_*` 各自表达领域；前缀不必等于模块名（`integration` 模块的 Agent 子域用 `agent_`）。
2. **单据按类型拆表，三段式命名**：`order_<docType>_<header|line|revision>`，`docType` 取 `po`（采购）、`exp`（报销），未来新类型按同规则扩展。
3. **跨类型查询用只读视图** `v_order_document`（UNION ALL），详情按 `docType` 路由到具体表。
4. **流程引擎与单据解耦**：`workflow_instance` 用 `business_type` + `business_id` + `business_version`，不建到单据表的外键。
5. **流程表统一 `workflow_` 前缀**：`workflow_definition` / `workflow_version` / `workflow_version_node` / `workflow_transition` / `workflow_node_template` / `workflow_node_rule` / `workflow_instance` / `workflow_node_instance` / `workflow_task` / `workflow_action`。
6. **索引、约束、视图随表名前缀**：`ix_order_po_header_status`、`fk_order_po_line_header_id`、`uq_order_exp_header_no`。
7. 迁移只增不改，从 **V33** 起分批执行；目标结构与映射见 [table-refactor.md](../design/table-refactor.md)。

## 后果

- 表数量从 35 张已建变为 41 张（单据 3→6，删 `sys_password_history` 1 张，4 张未建 Agent 表按新名直接建）。
- 公共列在每张单据头/体/修订表中重复，需要一份“公共列契约”约束字段一致。
- 新增单据类型 = 加 3 张表 + 一个视图分支，不再改已有表。
- 迁移期间旧表与新表并存，代码必须按新表实现，不能双写。

## 备选方案

| 方案 | 不采用的原因 |
|---|---|
| 单表 + `order_type`（OFBiz/ADempiere 风格） | 字段稀疏、类型专属约束难写，与“不同单据不同表”的目标冲突 |
| 混合：公共 header 索引 + 类型明细表 | 两套真源，查询与写入都要双表，容易漂移 |
| Agent 表用 `int_` 前缀 | 与集成域内其他表混在一起，不如 `agent_` 直观 |
