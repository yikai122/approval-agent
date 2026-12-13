# 工作流表结构重构设计

| 项目 | 内容 |
|---|---|
| 文档 | 工作流表结构重构设计（仓内规格） |
| 版本 | v1.0 |
| 日期 | 2026-12-13 |
| 状态 | 设计稿，待评审；未落地前不得声称已实现 |
| 上游 | `docs/db-design.md`、`docs/design/org.md`、`docs/design/workflow-definition.md` |
| 触发 | 引入“节点库”后，活动级审批人规则与模板级节点定义出现两套模型 |

> 本文回答“引入节点库后，工作流定义层与运行层怎么重新划分”。只给目标结构与迁移策略，不写实现代码。

## 1 重构动机

当前定义层是“版本内直接定义节点”：

```text
workflow_package → workflow_process → workflow_activity → workflow_participant
                                          节点（版本内）      审批人规则（活动级）
```

引入节点库后，矛盾有三处：

1. **节点无法复用**：同一“财务审批”节点在两条流程里要各配一遍，改一次要改两处。
2. **审批人规则挂错层**：`workflow_participant` 挂在活动上，而“谁审这个节点”本质属于**节点配置**，不属于某条流程。
3. **没有 Agent 节点的位置**：`workflow_activity.config` 是自由 JSON，Agent 的模型、Prompt、工具、预算无处约束。

## 2 目标模型

### 2.1 分层

```text
节点库（可复用）                流程模板（可发布）
workflow_node                   workflow_package
  ├─ workflow_node_participant    └─ workflow_process（版本）
  └─ (config jsonb：Agent 配置)         ├─ workflow_activity（引用节点 + 快照）
                                        └─ workflow_transition（条件流转）
```

一句话：**节点库定义“谁来做、怎么做”，流程模板定义“按什么顺序做、什么条件走哪条”。**

### 2.2 表清单

| 表 | 性质 | 职责 |
|---|---|---|
| `workflow_node` | **新增** | 节点库：编码、名称、执行者类型、通用配置 |
| `workflow_node_participant` | **新增** | 人工节点的办理人配置（人/部门） |
| `workflow_package` | 保留 | 流程模板身份 |
| `workflow_process` | 保留 | 模板版本、发布状态、定义快照 |
| `workflow_activity` | **改列** | 流程内节点：引用 `workflow_node` + 发布时快照 |
| `workflow_transition` | 保留 | 条件流转 |
| `workflow_participant` | **废弃** | 由 `workflow_node_participant` 取代，保留空表不再写入 |

### 2.3 新增：`workflow_node`

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `code` | `varchar(64)` | 否 | 节点编码，全局唯一 |
| `name` | `varchar(128)` | 否 | 节点名称 |
| `executor_type` | `varchar(16)` | 否 | `MANUAL` 或 `AGENT` |
| `description` | `varchar(255)` | 是 | 说明 |
| `config` | `jsonb` | 否 | 执行者无关配置（表单字段、展示、超时等） |
| `status` | `smallint` | 否 | 0 启用 / 1 停用 |

- 唯一：`uq_workflow_node_code (code) where is_deleted = false`
- 检查：`ck_workflow_node_executor (executor_type in ('MANUAL','AGENT'))`
- 开始/结束节点**不进库**，它们是流程标记，不是可复用节点。

### 2.4 新增：`workflow_node_participant`

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `node_id` | `bigint` | 否 | → `workflow_node.id` |
| `rule_type` | `varchar(16)` | 否 | `USER` / `DEPT` / `ROLE` |
| `source_id` | `bigint` | 是 | `USER → sys_user.id`；`DEPT → sys_dept.id`（为空表示申请人所在部门） |
| `dept_scope` | `varchar(16)` | 否 | `MANAGER` 或 `ALL`，仅 `DEPT` 有意义 |
| `allow_self_approval` | `boolean` | 否 | 默认 `false` |
| `priority` | `integer` | 否 | 规则顺序 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用 |

- 唯一：`uq_workflow_node_participant (node_id, rule_type, coalesce(source_id, 0)) where is_deleted = false`
- 检查：`rule_type in ('USER','DEPT')`、`dept_scope in ('MANAGER','ALL')`
- 约束：`executor_type = MANUAL` 的节点至少一条启用规则，否则发布被拒。

### 2.5 Agent 节点配置

不单开表，落在 `workflow_node.config`，结构固定：

```json
{
  "agent": {
    "profileCode": "PRE_REVIEW",
    "modelCode": "primary",
    "promptVersion": "v1",
    "toolScope": ["vendor_lookup", "invoice_history", "policy_search"],
    "budget": { "steps": 6, "tokens": 20000, "millis": 30000 },
    "canApprove": true
  }
}
```

`canApprove = true` 表示该 Agent 节点可以执行同意/拒绝并推进流程——这是对既有“Agent 只建议、不终审”约束的**主动反转**，必须在实现记录与验收中单独标注风险。

### 2.6 改列：`workflow_activity`

新增一列，语义收敛：

| 字段 | 变更 | 说明 |
|---|---|---|
| `node_id` | **新增** | → `workflow_node.id`；`SUBMIT`/`END` 时为空 |
| `node_type` | 取值收敛 | `SUBMIT` / `END` / `NODE`（引用节点库） |
| `config` | 语义变更 | 发布时写入节点配置**快照**，运行期只读快照，不读节点库最新值 |

约束：`node_type = NODE` 时 `node_id` 必填；`SUBMIT`/`END` 时 `node_id` 必须为空。

## 3 快照与版本语义

| 时机 | 行为 |
|---|---|
| 编辑节点库 | 只影响 `DRAFT` 版本；已发布版本不受影响 |
| 发布模板版本 | 把引用节点的 `workflow_node` + `workflow_node_participant` 快照写进 `workflow_activity.config` |
| 发起实例 | 实例锁定 `flow_version_id` 与 `definition_snapshot`，运行期不读节点库 |
| 节点库改配置 | 未发布版本下次发布时生效；已发布版本保持快照 |

**规则：运行期只读快照，不读节点库。** 否则改节点库会改变在途实例的行为。

## 4 运行层影响

| 表 | 影响 |
|---|---|
| `work_effort` | 无结构变化 |
| `work_effort_node` | 无结构变化；`node_definition_id` 仍指向 `workflow_activity.id`，快照列继续用 |
| `work_effort_party_assignment` | 无结构变化；人工任务仍只指向用户 |
| `work_effort_status` | 无结构变化；Agent 审批动作写 `actor_type = AGENT` |
| Agent 执行记录 | 复用已建的 `approval_agent_node_round`；需要时再补 `approval_agent_run` |

## 5 迁移策略

### 方案 A：只新增，旧表留空（未采用）

| 迁移 | 内容 |
|---|---|
| V19 | 建 `workflow_node` |
| V20 | 建 `workflow_node_participant` |
| V21 | `workflow_activity` 加 `node_id`；`node_type` 取值收敛 |
| V22 | 节点库种子（财务审批、部门主管、Agent 预审等） |
| V23 | 流程模板种子：两条默认流程改为引用节点库 |

- 优点：完全符合“迁移只新增表或列、不改已发布迁移”。
- 代价：`workflow_participant` 变成空壳，需在 `db-design.md` 标记废弃。

### 方案 B：允许删除旧表（已采用）

在 V19 里 `drop table workflow_participant`，直接以新模型重建。

- 优点：不存在两套模型并存的过渡期。
- 代价：突破“迁移只新增”的约定，需要明确记录为例外；回滚只能靠备份。

> 已按方案 B 落地：**V19** 建节点库结构，**V20** 节点权限码，**V21** 删除 `workflow_participant` 并把规则类型扩到 `USER/DEPT/ROLE`，**V22** 组织种子，**V23** 按节点库重建两条内置流程。

## 6 与既有文档的冲突

| 冲突 | 处理 |
|---|---|
| 外部文档与 SRS 规定“Agent 只建议、不终审” | 本次按用户决定反转为“Agent 节点可审批”，必须在实现记录、SRS、外部文档中同步标注，不能静默改 |
| `scope-workflow.md` 把“固定两条流程、无设计器”列为必做 | 已触发“可配置审批矩阵”按需项，按主动扩范围处理 |
| `workflow_participant` 被废弃 | 更新 `db-design.md` 表清单与字段字典，标注废弃而非删除 |

## 7 落地顺序

```text
1. V19 / V20：节点库两表
2. V21：workflow_activity.node_id
3. 节点库管理接口 + 办理人配置（选人/选部门，级联）
4. 模板引用节点 + 发布快照
5. 运行时：活动 → 节点实例 → 办理人解析
6. 配置页：节点库页 + 模板页（选节点）
7. 种子：两条默认流程引用节点库
```

## 8 验收标准

1. 节点库可增删改查；编码全局唯一；开始/结束节点不在库中。
2. 人工节点至少一条办理人规则；`USER` 的 `source_id` 属于所选部门。
3. Agent 节点配置完整：profile、模型、Prompt 版本、工具白名单、预算、`canApprove`。
4. 模板发布时把节点配置快照进 `workflow_activity.config`；发布后改节点库不影响已发布版本。
5. 运行期只读快照：改节点库不改变在途实例行为。
6. `workflow_participant` 不再被任何代码写入（方案 A）。
7. `db-design.md` 的表清单、字段字典与废弃标记同步更新。
