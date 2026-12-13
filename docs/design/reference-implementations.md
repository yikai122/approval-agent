# 开源参考实现对照（可配置审批流）

| 项目 | 内容 |
|---|---|
| 文档 | 开源参考实现对照（仓内规格） |
| 版本 | v1.0 |
| 日期 | 2026-12-13 |
| 状态 | 调研记录；结论进入 `docs/design/workflow-definition.md`，本文不单独定行为 |
| 取码方式 | 本机临时目录 `%TEMP%\dsh-refs`（不提交仓库） |

> 目的：我们写代码前先对齐成熟实现的**做法**，不凭空发明。本文只记录"谁怎么解决、我们借哪条、为什么不借哪条"，不复制源码进仓库。

## 1 选型：三个项目各回答一个问题

| 项目 | 语言 / 许可 | 回答的问题 | 为什么选它 |
|---|---|---|---|
| **Frappe / ERPNext Workflow** | Python / MIT | 流程定义、状态与流转、条件、审批角色、发布 | 数据模型与我们最接近：流程 → 状态 → 流转 → 条件 → 角色；而且它的条件是**结构化数据**，不是任意脚本 |
| **Flowable** | Java / Apache-2.0 | 用户任务的候选人/候选组、多人协作的完成条件 | BPMN 里 candidateUsers / candidateGroups / multiInstance 的语义定义最完整 |
| **warm-flow（Dromara）** | Java / Apache-2.0 | 或签/会签/票签的工程编码、条件表达式策略 | 中文审批场景最贴近；但它用 SpEL 求值，正好做反面参考 |

> Odoo 的 Approvals 属**企业版模块**，社区仓库无源码，本次取不到；不做参考。

## 2 关键实现位置

| 来源 | 文件 |
|---|---|
| Frappe 流程定义与校验 | [`frappe/workflow/doctype/workflow/workflow.py`](https://github.com/frappe/frappe/blob/develop/frappe/workflow/doctype/workflow/workflow.py) |
| Frappe 动作与转角色 | [`frappe/workflow/doctype/workflow_action/workflow_action.py`](https://github.com/frappe/frappe/blob/develop/frappe/workflow/doctype/workflow_action/workflow_action.py) |
| Flowable 用户任务候选人 | [`UserTaskActivityBehavior.java`](https://github.com/flowable/flowable-engine/blob/main/modules/flowable-engine/src/main/java/org/flowable/engine/impl/bpmn/behavior/UserTaskActivityBehavior.java) |
| Flowable 多实例完成条件 | [`MultiInstanceActivityBehavior.java`](https://github.com/flowable/flowable-engine/blob/main/modules/flowable-engine/src/main/java/org/flowable/engine/impl/bpmn/behavior/MultiInstanceActivityBehavior.java) |
| warm-flow 协作类型 | [`CooperateType.java`](https://github.com/dromara/warm-flow/blob/master/warm-flow-core/src/main/java/org/dromara/warm/flow/core/enums/CooperateType.java) |
| warm-flow 条件策略 | [`ConditionStrategyDefault.java`](https://github.com/dromara/warm-flow/blob/master/warm-flow-plugin/warm-flow-plugin-modes/warm-flow-plugin-modes-sb/src/main/java/org/dromara/warm/plugin/modes/sb/expression/ConditionStrategyDefault.java) |

## 3 能力对照

| 能力 | Frappe | Flowable | warm-flow | 我们的取舍 |
|---|---|---|---|---|
| 流程定义 | `Workflow` + `states[]` + `transitions[]` 三张子表 | BPMN XML + 部署版本 | 定义 + 节点 + 跳转 | 沿用现有 5 张表 |
| 流转条件 | **结构化条件行**（field / condition / value），编译成查询或逐条比较 | 表达式（UEL/JUEL） | SpEL（`default@@${...}`） | **借 Frappe**：结构化 DSL，禁止 eval |
| 字段校验 | 保存时校验字段属于该 DocType | BPMN 模型校验 | 无 | **借 Frappe**：字段白名单 |
| 未设值语义 | 字段为空时条件**不成立** | 表达式自行处理 null | 由 SpEL 决定 | **借 Frappe**：缺值不等于 0 |
| 审批人 | `allowed` 只支持**角色**，加 `allow_self_approval` 开关 | `candidateUsers` / `candidateGroups` | 办理人表达式（role:1、用户 ID） | 借 Flowable 的"人 + 组"分层，借 Frappe 的自我审批开关 |
| 或签 | 同一动作多个角色都能做，先到先得 | `candidateUsers/Groups`：候选人池，认领后完成 | `ratio = 0` | **借 Flowable**：多条待办，`ANY` |
| 会签 | 无 | `multiInstance` + `completionCondition`（`nrOfCompleted/Instances`） | `ratio = 100` | 本轮仍 `ANY`；`ALL` 按 Flowable 的完成条件思路扩展 |
| 票签 | 无 | 完成条件可写任意表达式 | `ratio 1–99` 或 `passCount/rejectCount` | 不做 |
| 版本发布 | 同一 DocType 可多个流程，按 `priority` 匹配；同优先级必须**条件互斥** | 部署 + 版本号 | 定义版本 | **借 Frappe 的互斥校验**，借 Flowable 的"发布即冻结" |
| 状态机合法性 | 按 `docstatus` 校验非法流转 | BPMN 校验 | 节点类型约束 | 借其"发布前拒绝非法流转" |

## 4 逐条借鉴

### 4.1 条件：结构化数据，不是字符串

Frappe 的条件是子表行 `(field, condition, value)`，`validate_fields_in_conditions` 保证字段真实存在，求值时逐条比较且**字段为空视为不匹配**：

```text
applies_to(doc) = all(
    doc.get(field) is not None and compare(doc.get(field), op, value)
)
```

**我们的做法**：沿用 `docs/design/workflow-definition.md` 的 JSON DSL，但把 Frappe 的两条语义固化进去：

1. 字段必须在白名单内，否则保存即拒绝。
2. 字段缺失 → 该比较为 `false`（不等于"等于 0"）。

### 4.2 互斥校验：同优先级不能同时命中

Frappe `validate_no_ambiguous_peer`：同优先级的两条流程如果能同时匹配同一单据，直接拒绝保存，避免"谁先匹配谁赢"的隐性歧义。它还做了区间矛盾检测（`is_empty_range`）、单值钉住检测（`get_pinned_value`）。

**我们的做法**：在同一流程版本内，对**同优先级**的多条流转做互斥校验——能证明"不可能同时命中"才允许保存；证明不了就要求改优先级。至少实现：

- 同一字段上的 `=` 与区间矛盾检测。
- 同一字段上两个互斥的 `=` 值 → 可证明互斥。
- 其余情况无法证明 → 要求不同优先级，不猜测。

### 4.3 审批人：候选池 + 自我审批开关

Flowable 把"谁来做"拆成三层：`assignee`（直接指派）、`candidateUsers`（候选人池）、`candidateGroups`（候选组池）。池内的人认领后完成，天然就是或签。

Frappe 的流转上有 `allowed`（角色）和 `allow_self_approval`（是否允许申请人自己审）。

**我们的做法**：

- `USER` → 等价 `assignee` / `candidateUsers`（单人或指定集合）。
- `DEPT` + `MANAGER` → 等价"组内唯一负责人"。
- `DEPT` + `ALL` → 等价 `candidateGroups`（组内全员进候选池，`ANY`）。
- 新增 `allow_self_approval` 开关（默认关），落到 `workflow_participant` 上；关闭时申请人自己的单据不生成待办。

### 4.4 多实例完成条件（为会签预留）

Flowable 用 `collectionExpression` 展开多人，用 `completionCondition` 判断何时算完成，可用变量 `nrOfCompletedInstances` / `nrOfInstances` / `nrOfActiveInstances`。

**我们的做法**：`work_effort_node.completion_mode` 现在只有 `ANY`。扩展时照这个思路：

- `ANY`：`nrOfCompletedInstances >= 1`，其余任务 `DONE`。
- `ALL`：`nrOfCompletedInstances == nrOfInstances`，任一 `REJECTED` 则整体失败。
- 不引入 `1–99` 的比例票签。

### 4.5 协作类型编码（参考，不照搬）

warm-flow 用一个 `ratio` 字段同时表达三种模式：`0` = 或签，`100` = 会签，`1–99` = 票签。紧凑，但语义藏在数字里，配置页无法自我解释。

**我们的做法**：用显式枚举 `completion_mode = ANY | ALL`，不用数字比例。可读性优先于紧凑。

### 4.6 版本发布

Flowable：部署即产生新版本，运行中的实例绑旧版本。Frappe：同一 DocType 的多个流程按 `priority` 匹配，`is_active` 控制生效。

**我们的做法**：已定稿的 `DRAFT / PUBLISHED / DISABLED`，发布冻结、实例锁版本。额外借 Frappe 一条：**同一 `order_type` 下最多一个 `PUBLISHED` 的"兜底"流程**（无条件的），避免两个兜底流程同时生效。

## 5 明确不借鉴

| 不借鉴 | 原因 |
|---|---|
| warm-flow 的 SpEL 求值 | 流程定义能执行任意 Spring 表达式，等于把配置面变成代码执行面；与"不执行模型/配置生成的代码"冲突 |
| Flowable 的 BPMN 引擎与 XML 模型 | 引入完整 BPMN 引擎（网关、子流程、事件）远超两条审批流程的需要 |
| Frappe 的"每个 DocType 一个状态字段" | 我们的实例状态在 `work_effort`，单据状态是投影，模型不同 |
| Frappe 的 `Workflow` 与 `WorkflowAction` 双写 | 它靠预生成待办记录；我们用 `work_effort_party_assignment` 单源 |

## 6 落地到代码结构

| 类 | 职责 | 参考来源 |
|---|---|---|
| `ConditionExpression`（sealed / record） | DSL 的内存表示：And / Or / Not / Comparison | Frappe 条件行 + 我们的嵌套需求 |
| `ConditionValidator` | 字段白名单、类型、深度、节点数、未知键拒绝 | Frappe `validate_fields_in_conditions` |
| `ConditionEvaluator` | 纯函数求值，字段缺失返回 false | Frappe `applies_to`、`compare` |
| `TransitionSelector` | 按 priority 升序，第一条为 true 的胜出；全不匹配报错 | Frappe 优先级匹配 |
| `TransitionAmbiguityChecker` | 同优先级互斥校验 | Frappe `validate_no_ambiguous_peer` |
| `AssigneeResolver` | USER / DEPT(MANAGER|ALL) / ROLE / FALLBACK 展开 | Flowable candidate 语义 |
| `DefinitionValidator` | 发布前：有 SUBMIT/END、节点可达、人工节点有规则、条件可解析、互斥通过 | Frappe `validate` + Flowable 部署校验 |
| `CompletionModeHandler` | ANY / ALL 完成判定 | Flowable `completionCondition` |

**测试计划**（照参考实现的反例补）：

1. 字段不存在 → 保存拒绝。
2. 字段为空 → 条件不成立（不是 0 命中）。
3. 同优先级两条可同时命中的流转 → 保存拒绝。
4. 表达式超深/超节点/未知操作符 → 拒绝。
5. `DEPT + ALL` → 部门每人一条任务，`ANY` 一人处理即推进。
6. 无流转匹配 → 阻断并记录原因，不静默推进。
7. 申请人自审开关关闭时 → 不生成申请人自己的待办。

## 7 引用与许可

| 项目 | 许可 | 我们怎么用 |
|---|---|---|
| Frappe | MIT | 只借设计思路与校验算法，不复制代码 |
| Flowable | Apache-2.0 | 只借语义定义，不复制引擎代码 |
| warm-flow | Apache-2.0 | 只作对照，不复制 |

若将来复制任何代码片段，必须在提交信息与源文件头注明来源、版本与许可证。

## 8 遗留

- Odoo Approvals 为企业版，未取到源码；如后续需要，需另找社区替代（如 `approvals` 社区实现）。
- Frappe 的 `is_transition_condition_satisfied` 实现未单独取码，语义可由 4.1 的 `applies_to` 等价推断。
