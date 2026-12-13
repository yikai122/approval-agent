# 可配置审批流程设计

| 项目 | 内容 |
|---|---|
| 文档 | 可配置审批流程设计（仓内规格） |
| 版本 | v1.0 |
| 日期 | 2026-12-13 |
| 状态 | 设计稿，待评审后实施；未落地前不得声称已实现 |
| 上游 | `docs/db-design.md`、`docs/design/org.md` |
| 下游 | 流程定义管理接口、条件表达式求值、审批人解析改造、配置页 |

> 本文回答“管理员怎么自定义流程、条件怎么配、审批人怎么选、版本怎么管”。表结构以 `docs/db-design.md` 为准；本文只新增两处列变更。借鉴来源与取舍见 [reference-implementations.md](./reference-implementations.md)。
>
> **时效说明**：本文写于节点库重构前，文中 `workflow_participant` 已在 V21 删除，审批人规则现落在 `workflow_node_participant`；以 [workflow-schema-refactor.md](./workflow-schema-refactor.md) 与 `db-design.md` 为准。

## 1 目的与边界

### 1.1 目的

把当前“两条写死的流程”升级为“管理员可配置的流程定义”，让金额阈值、单据类型、部门分支与审批人都能在界面上配置，而不是改代码或改种子。

### 1.2 边界

- **范围内**：表格化的流程配置页、节点与流转的写接口、结构化条件表达式引擎、审批人配置（部门/用户）、版本发布与停用。
- **范围外**：拖拽式图形设计器（OFBiz 也没有）、并行网关、子流程、会签计数、任意脚本或 `eval` 表达式。
- **模型复用**：沿用 `workflow_package` / `workflow_process` / `workflow_activity` / `workflow_transition` / `workflow_participant` 五张表，只给 `workflow_participant` 新增一列。

## 2 借鉴 OFBiz 的边界

OFBiz 的 `Workflow*` 是**数据模型驱动**：流程包 → 版本 → 节点 → 流转（边带条件）→ 参与者。它没有图形设计器，配置就是写数据行。

本设计沿用这一分层，但**不照搬**它的实现（该组件在 OFBiz 里已废弃），只借三件事：

1. 定义与运行分离，版本锁定。
2. 分支挂在边的条件上，按优先级匹配。
3. 参与者是数据，指向具体人或部门。

## 3 模型与表变更

### 3.1 复用现有结构

| 概念 | 表 | 现有关键列 |
|---|---|---|
| 流程 | `workflow_package` | `code`、`order_type`、`status` |
| 版本 | `workflow_process` | `version_no`、`status`（DRAFT / PUBLISHED / DISABLED）、`definition_snapshot` |
| 节点 | `workflow_activity` | `node_code`、`node_type`、`"order"`、`config`（jsonb） |
| 流转 | `workflow_transition` | `from_node_id`、`to_node_id`、`condition_type`、`condition_expr`（jsonb）、`priority` |
| 审批人规则 | `workflow_participant` | `rule_type`、`source_id`、`priority`、`status` |

### 3.2 新增列

| 表 | 列 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|---|
| `workflow_participant` | `dept_scope` | `varchar(16)` | 否 | `MANAGER` | 仅 `rule_type = DEPT` 时有意义：`MANAGER` 取部门主管，`ALL` 展开部门全员 |
| `workflow_participant` | `allow_self_approval` | `boolean` | 否 | `false` | 关闭时不为申请人本人生成待办（职责分离）；参考 Frappe 的同名开关 |

约束：`ck_workflow_participant_dept_scope (dept_scope in ('MANAGER','ALL'))`；`rule_type <> 'DEPT'` 时该列忽略，不参与解析。

> 已发布迁移不得修改，该列由新迁移新增。

## 4 流程配置页（表格式）

一个页面四块，全部是表单，不做画布：

```text
[流程列表]  新建流程 / 查看版本 / 发布 / 停用
   ↓
[版本信息]  版本号、开始节点、状态（只读）
   ↓
[节点列表]  新增节点 / 编辑 / 删除 / 排序
   ↓
[流转规则]  新增流转 / 编辑条件 / 调整优先级
   ↓
[审批人规则]  挂在人工节点上，选部门或选人
```

### 4.1 配置项

| 区域 | 字段 | 校验 |
|---|---|---|
| 流程 | `code`、`name`、`order_type` | 编码唯一；`order_type` 仅 `PURCHASE` / `EXPENSE_REIMBURSEMENT` |
| 节点 | `node_code`、`node_type`、`name`、`order`、`config` | 版本内节点编码唯一；必须有且仅有一个 `SUBMIT` 与一个 `END` |
| 流转 | 来源、目标、`condition_type`、`condition_expr`、`priority` | 同版本内；条件可解析；优先级不重复 |
| 审批人 | `rule_type`、`source_id`、`dept_scope`、`priority` | 人工节点至少一条启用规则 |

### 4.2 审批人选择（级联）

```text
规则类型：○ 部门   ○ 用户
① 选部门（下拉，两级）
② 若选“部门”：再选范围 [○ 主管  ○ 全员]
③ 若选“用户”：在①所选部门下再选用户
```

服务端校验：`rule_type = USER` 时，`source_id` 必须存在且其 `dept_id` 等于所选部门；`rule_type = DEPT` 时，`source_id` 为 `sys_dept.id`，**为空表示“申请人所在部门”（动态部门）**。

## 5 条件表达式（结构化 DSL）

### 5.1 结构

不存字符串表达式，存 JSON AST。节点求值时只做树遍历，不做 `eval`、不解析代码。

```json
{
  "and": [
    { "field": "order_type", "op": "eq", "value": "PURCHASE" },
    { "field": "total_amount", "op": "gt", "value": 5000 }
  ]
}
```

逻辑节点：`and`、`or`、`not`（数组或子树）。
比较节点：`{ "field": <字段名>, "op": <操作符>, "value": <字面量或数组> }`。

### 5.2 字段白名单

只允许从单据与运行上下文中取以下字段，未登记字段一律拒绝：

| 字段 | 来源 | 类型 |
|---|---|---|
| `order_type` | `order_header.order_type` | 字符串 |
| `total_amount` | `order_header_change.total_amount` | 数字 |
| `currency` | `order_header_change.currency` | 字符串 |
| `applicant_id` | `order_header.applicant_id` | 数字 |
| `dept_id` | `order_header.dept_id` | 数字 |
| `item_count` | 明细行数 | 数字 |
| `has_invoice` | `invoice_no` 是否为空 | 布尔 |

### 5.3 操作符

| 类别 | 操作符 |
|---|---|
| 比较 | `eq`、`ne`、`gt`、`gte`、`lt`、`lte` |
| 集合 | `in`、`not_in` |
| 区间 | `between`（`value` 为两元素数组） |
| 空值 | `is_null`、`is_not_null` |
| 逻辑 | `and`、`or`、`not` |

### 5.4 求值语义

1. 按 `workflow_transition.priority` 升序匹配，**第一条求值为 `true` 的流转胜出**。
2. `condition_type = ALWAYS` 视为恒真，用于兜底边（优先级最大）。
3. 没有任何流转匹配 → 拒绝推进，记录 `NO_TRANSITION_MATCHED`，不静默走默认。
4. 字段缺失视为“未求值”，与 `false` 区分：`and` 中任一为 `false` 即 `false`；`or` 中任一为 `true` 即 `true`；其余情况为“未求值”，不能当 `true`。
5. 同优先级的流转必须能**证明互斥**（不可能同时命中），否则发布被拒——避免“谁先匹配谁赢”的隐性歧义。无法证明互斥时，要求改优先级，不靠猜测（参考 Frappe `validate_no_ambiguous_peer`）。

### 5.5 安全约束（必须实现）

| 约束 | 值 |
|---|---|
| 表达式最大深度 | 10 层 |
| 单表达式最大节点数 | 50 |
| 允许的键 | 仅 `and` / `or` / `not` / `field` / `op` / `value` |
| 未知字段、未知操作符 | 保存时拒绝，运行时拒绝 |
| 类型不匹配（字符串字段比大小） | 保存时拒绝 |
| 执行方式 | 树遍历，禁止 `eval`、脚本引擎、反射调用 |

## 6 版本与发布

| 状态 | 含义 | 允许操作 |
|---|---|---|
| `DRAFT` | 草稿，可编辑 | 改节点、流转、审批人；发布 |
| `PUBLISHED` | 已发布，冻结 | 不可改；可停用；可发起实例 |
| `DISABLED` | 停用 | 不可发起；不可改 |

规则：

- 一个流程同一时刻**最多一个 `PUBLISHED` 版本**；发布新版本时旧版本转 `DISABLED`。
- 实例发起时锁定 `flow_version_id` 与 `definition_snapshot`；在途实例不受新版本影响。
- 发布前校验：至少一个 `SUBMIT`、至少一个 `END`、所有人工节点有启用规则、所有节点可达、`condition_expr` 可解析、同优先级流转互斥可证明。

## 7 运行时路由

```text
节点完成 → 取该节点的所有 workflow_transition（按 priority 升序）
        → 逐条求值 condition_expr
        → 第一条 true 的目标节点作为下一节点
        → 目标节点激活：按 workflow_participant 解析审批人
```

审批人解析：

```text
rule_type = USER    → source_id 指向的用户
rule_type = DEPT    → source_id 为空：取申请人所在部门；非空：取指定部门。
                      dept_scope = MANAGER：取该部门 manager_id
                      dept_scope = ALL：取该部门全部在职用户，每人一条任务
rule_type = ROLE    → 该角色下全部在职用户（沿用现有语义）
rule_type = FALLBACK→ 兜底
```

任一规则解析为空 → 阻断节点，记录 `ASSIGNEE_NOT_RESOLVED`，不回落管理员。

`allow_self_approval = false` 时，从解析结果中剔除申请人本人；剔除后为空，按“解析为空”处理。

## 8 接口清单

| 能力 | 接口 | 权限 |
|---|---|---|
| 流程列表 | `GET /api/workflows` | `workflow:list` |
| 流程详情（含版本、节点、流转、审批人） | `GET /api/workflows/{id}` | `workflow:list` |
| 新建流程 | `POST /api/workflows` | `workflow:update` |
| 新建版本 | `POST /api/workflows/{id}/versions` | `workflow:update` |
| 保存节点 | `PUT /api/workflows/versions/{versionId}/activities` | `workflow:update` |
| 保存流转 | `PUT /api/workflows/versions/{versionId}/transitions` | `workflow:update` |
| 保存审批人规则 | `PUT /api/workflows/activities/{activityId}/participants` | `workflow:update` |
| 发布 | `POST /api/workflows/versions/{versionId}/publish` | `workflow:update` |
| 停用 | `POST /api/workflows/versions/{versionId}/disable` | `workflow:update` |

> 现有 `GET /api/workflows` 只返回流程列表，需扩展详情；其余为新增。

## 9 实施顺序

| 序号 | 工作 | 依赖 |
|---|---|---|
| 1 | `workflow_participant.dept_scope` 列 + 检查约束 | — |
| 2 | 表达式 DSL 解析与求值（纯函数 + 单测） | — |
| 3 | 流程定义写接口 + 发布校验 | 1、2 |
| 4 | 运行时路由改造：用流转选下一节点 | 2、3 |
| 5 | 审批人解析改造：DEPT 的 MANAGER/ALL、USER 校验部门 | 1 |
| 6 | 配置页（表格） | 3 |
| 7 | 默认两条流程重配（金额分支示例） | 3–5 |

**2 必须单独先做**：表达式引擎是纯逻辑，可以脱离流程先写完并测透，不要和路由改造搅在一起。

## 10 未决问题

| # | 事项 | 说明 |
|---|---|---|
| 1 | 字段白名单是否需要加“预审建议” | 依赖判定内核，当前未实现 |
| 2 | `ROLE` 规则是否也要支持“全员/首个”范围 | 当前只取第一个可用用户 |
| 3 | 金额阈值放表达式里，还是做成独立“审批矩阵”配置 | 表达式更灵活，矩阵更易读 |
| 4 | 停用版本时在途实例是否要阻断 | 建议不阻断，按锁定的快照继续 |

## 11 验收标准

1. 管理员能在配置页新建流程、加节点、加流转、配审批人，并发布。
2. 发布前校验能拦住：缺 `END`、人工节点无规则、条件不可解析、同版本节点编码重复。
3. 表达式 DSL 对未知字段、未知操作符、超深、超节点数、类型不匹配一律拒绝。
4. 金额分支可配：小额走两节点，大额走三节点，阈值由配置决定，不是硬编码。
5. 节点选“部门 + 全员”时，该部门每个在职用户各生成一条任务，任一人处理即推进。
6. 节点选“用户”时，只能选到所选部门下的用户。
7. 流转无匹配时阻断并记录 `NO_TRANSITION_MATCHED`，不静默推进。
8. 已发布版本不可修改；发布新版本不影响在途实例。
