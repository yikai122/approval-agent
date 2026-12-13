# 表结构重构（目标结构）

| 项目 | 内容 |
|---|---|
| 文档编号 | DESIGN-TABLE-001 |
| 版本 | v0.1 |
| 状态 | 已生效（V33–V40 迁移已编写） |
| 真源 | 是（目标表结构） |
| 上游 | [module-design.md](../module-design.md)、[ADR-0004](../adr/0004-table-refactor.md) |
| 更新触发 | 表名、归属或分表策略变化 |

> 当前库已执行到 V40，表结构已切换为目标结构。本文保留为目标结构与迁移记录；`db-design.md` 已同步为现状真源。

## 1 命名规则

| 维度 | 规则 | 示例 |
|---|---|---|
| 前缀 | 表达领域/模块 | `order_`、`workflow_`、`md_`、`agent_`、`sys_` |
| 单据 | `order_<docType>_<part>` | `order_po_header` |
| 单据语义 | `po` 采购、`exp` 报销，未来 `tr` 差旅 | `order_exp_line` |
| 结构角色 | `header` 头、`line` 体、`revision` 修订 | `order_po_revision` |
| 身份/平台 | `sys_*`，归属在 db-design 写明 | `sys_user`、`sys_audit_log` |
| 索引/约束/视图 | 跟随表名 | `ix_order_po_header_status`、`v_order_document` |

## 2 全部表映射

### identity（12 → 11）

| 现表 | 目标 | 动作 |
|---|---|---|
| `sys_user` | `sys_user` | 保留，删列 `must_change_password` |
| `sys_role` / `sys_permission` / `sys_dept` / `sys_post` | 同名 | 保留 |
| `sys_user_role` / `sys_user_post` / `sys_role_permission` / `sys_role_dept` | 同名 | 保留 |
| `sys_login_log` / `sys_user_session` | 同名 | 保留 |
| `sys_password_history` | — | 删除（功能移出范围） |

### platform（4）

`sys_audit_log`、`sys_dict_type`、`sys_dict_data`、`sys_config` 全部保留。

### order（3 → 6）

| 现表 | 目标 | 动作 |
|---|---|---|
| `order_header` | `order_po_header` + `order_exp_header` | 按 `order_type` 拆表 |
| `order_header_change` | `order_po_revision` + `order_exp_revision` | 按所属 header 拆表 |
| `order_item` | `order_po_line` + `order_exp_line` | 按所属 revision 拆表 |
| — | `v_order_document` | 新增只读视图 |

### workflow（10 → 10）

| 现表 | 目标 |
|---|---|
| `workflow_package` | `workflow_definition` |
| `workflow_process` | `workflow_version` |
| `workflow_activity` | `workflow_version_node` |
| `workflow_transition` | 保留 |
| `workflow_node` | `workflow_node_template` |
| `workflow_node_participant` | `workflow_node_rule` |
| `work_effort` | `workflow_instance` |
| `work_effort_node` | `workflow_node_instance` |
| `work_effort_party_assignment` | `workflow_task` |
| `work_effort_status` | `workflow_action` |

### masterdata（4 → 4）

`approval_ref_vendor/invoice/budget/policy` → `md_vendor` / `md_invoice` / `md_budget` / `md_policy`。

### integration / Agent（6 → 6）

| 现表 | 目标 |
|---|---|
| `approval_job` | `agent_job` |
| `approval_agent_node_round` | `agent_round` |
| `approval_decision`（未建） | `agent_decision` |
| `approval_agent_run`（未建） | `agent_run` |
| `approval_agent_call`（未建） | `agent_call` |
| `approval_trace_event`（未建） | `agent_trace_event` |

## 3 单据表目标结构

### 3.1 公共列契约

所有 `*_header`：

```text
id, uuid, is_deleted, created_time, updated_time, deleted_time, created_id, updated_id, deleted_id,
order_no, order_type, document_status, status, revision_no,
applicant_id, applicant_name, dept_id, dept_name,
current_revision_id, current_step, total_steps, current_node_code, current_approver_id,
submitted_at, finished_at, close_reason
```

所有 `*_line`：

```text
id, uuid, is_deleted, created_time, updated_time, deleted_time, created_id, updated_id, deleted_id,
header_id, revision_id, seq_no, item_type, item_name, description,
quantity, unit, unit_price, tax_rate, discount_amount, amount_ex_tax, tax_amount, amount, business_fields
```

所有 `*_revision`：

```text
id, uuid, is_deleted, ..., header_id, revision_no, title, reason,
invoice_no, invoice_date, currency,
amount_ex_tax, tax_amount, total_amount,
budget_id, cost_center, project_code, payment_method, urgency,
attachment_count, related_order_no, business_fields, is_synthetic, dataset_version, submitted_at
```

### 3.2 类型专属列

| 表 | 专属列 |
|---|---|
| `order_po_revision` | `vendor_id`、`vendor_name`、`purchase_mode`、`expect_arrival_date`、`contract_no`、`payment_terms` |
| `order_po_line` | `spec`、`category_code`、`material_code`、`asset_flag` |
| `order_exp_revision` | `expense_category`、`expense_date`、`payee_name`、`payee_account`、`reimbursement_type`、`loan_offset_amount` |
| `order_exp_line` | `expense_date`、`category_code` |

### 3.3 视图

```sql
create view v_order_document as
select 'PO' as doc_type, id, uuid, order_no, status, document_status, applicant_id, dept_id,
       amount_total, current_node_code, current_approver_id, submitted_at, created_time
from order_po_header where is_deleted = false
union all
select 'EXP', id, uuid, order_no, status, document_status, applicant_id, dept_id,
       amount_total, current_node_code, current_approver_id, submitted_at, created_time
from order_exp_header where is_deleted = false;
```

## 4 流程运行态目标结构

`workflow_instance` 去掉对单据表的外键：

```text
business_type      varchar(32)   -- PO / EXP
business_id        bigint        -- 单据头 id
business_version   bigint        -- 修订号
definition_version bigint        -- 原 flow_version_id
variables          jsonb
```

`workflow_node_instance`、`workflow_task`、`workflow_action` 中的 `change_id` 统一改为 `business_version`；`workflow_task` 补 `due_at`；`workflow_action` 补 `reason_code`。

## 5 迁移批次

V33–V40 已在开发库 `approval_dev` 执行成功，schema 版本 v40；迁移文件在 `spring/src/main/resources/db/migration`。

| 批次 | 内容 | 结果 |
|---|---|---|
| V33 | 建 `order_po_*`、`order_exp_*` 六张表与 `v_order_document` | 已执行 |
| V34 | 按 `order_type` 从 `order_*` 拆数据写入新表 | 已执行 |
| V35 | 删 `order_header`、`order_header_change`、`order_item` | 已执行 |
| V36 | workflow 定义/模板 6 张改名 + 索引/约束改名 | 已执行 |
| V37 | workflow 运行 4 张改名 + 字段重构（`business_*`） | 已执行 |
| V38 | masterdata 4 张改名为 `md_*` | 已执行 |
| V39 | agent 2 张已建改名；4 张未建按 `agent_*` 直接建 | 已执行 |
| V40 | 删 `sys_password_history`、`sys_user.must_change_password` | 已执行 |

## 6 注意事项

- PostgreSQL `ALTER TABLE RENAME` 不改索引/约束名，迁移里必须同步 `ALTER INDEX ... RENAME TO`。
- 单据公共列重复，靠本文件 3.1 与代码中的基类/常量保证一致。
- 视图只用于跨类型列表；写操作与详情必须按 `docType` 路由到具体表。
- 迁移完成前，`db-design.md` 仍是现状真源；完成后同步切换表名并删除本文的“目标”字样。
