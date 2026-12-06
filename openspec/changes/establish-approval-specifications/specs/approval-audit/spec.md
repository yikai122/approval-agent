# Spec Delta

## Purpose

定义审批判定的 Trace 记录、两态依据追溯与零外部调用的静态回放，使每次结论、Plan/ReAct 复核与行动草稿确认可审计、可复核。

## ADDED Requirements

### Requirement: Trace 关联与关键步骤

系统 SHALL 为每次判定生成 Trace 标识并与审批单关联，按序记录输入校验、规则命中、候选召回、Plan 证据项、ReAct 复核、工具调用、模型调用（如有）、用量、行动草稿与两态建议；每个步骤 SHALL 带时间戳与结果摘要。

#### Scenario: 完整 Trace

- **WHEN** 审批单完成判定
- **THEN** 可按审批单标识取得有序步骤、时间戳与各步骤结果

#### Scenario: Agent 步骤可见

- **WHEN** 审批单经过 Agent 预审
- **THEN** Trace 包含 Plan 项状态、ReAct 复核、每次动作、Observation 摘要、用量与终止原因

#### Scenario: 草稿确认可见

- **WHEN** 人工接受、编辑或拒绝行动草稿
- **THEN** Trace 记录草稿来源、人工操作与最终结果

#### Scenario: 循环结束后人工接管

- **WHEN** Agent 节点终止并路由到人工节点
- **THEN** Trace 记录节点结果、路由与人工任务分派；Agent 运行期间不产生人工操作事件

### Requirement: 流程操作可追溯

系统 SHALL 按序记录流程版本与定义快照锁定、节点进入与完成、流转条件命中、审批人解析、任务生成与关闭，以及人工同意、拒绝、打回、重新提交、撤回与行动草稿确认；每条流程事件 MUST 关联审批实例、节点、任务（如有）、操作人（如有）与时间。

#### Scenario: 追溯任务分派

- **WHEN** 审查者查看一条人工任务的来源
- **THEN** 可定位触发节点、流转条件、审批人规则与解析出的处理人

#### Scenario: 追溯人工拒签

- **WHEN** 审查者查看一次最终拒绝
- **THEN** 可定位处理任务、审批人、拒绝意见、时间与前置两态证据

### Requirement: 判定依据可追溯

每条结论与原因码 SHALL 能追溯到触发它的规则、证据引用与适用的数据、规则、Prompt、模型和代码版本；`NOT_PASS` 因不确定未解决时 MUST 可追溯到 `UNRESOLVED_UNCERTAINTY` 与缺口。

#### Scenario: 原因码定位证据

- **WHEN** 审查者查看 `AMOUNT_OVER_LIMIT`
- **THEN** 可定位适用限额、申请金额、规则版本与制度版本

#### Scenario: 定位运行版本

- **WHEN** 审查者查看一条经过 Agent 增强的结论
- **THEN** 可定位 Prompt、模型、采样参数与代码版本

#### Scenario: 追溯不确定结论

- **WHEN** 审查者查看一条 `NOT_PASS + UNRESOLVED_UNCERTAINTY`
- **THEN** 可定位未解决项、ReAct 步数与证据缺口

### Requirement: 静态回放

系统 SHALL 仅使用已存储的输入快照、规则与版本快照以及 Trace 事件执行回放，MUST NOT 发起外部模型或工具调用，MUST NOT 写入业务数据；回放结论与原结论不一致时 SHALL 输出差异报告并记录 `REPLAY_MISMATCH`。

#### Scenario: 回放一致

- **WHEN** 对一条已完成判定执行静态回放
- **THEN** 回放复现原结论与原因码，且外部调用为零

#### Scenario: 回放不一致

- **WHEN** Trace、输入快照或版本快照缺失或版本不匹配导致无法复现
- **THEN** 输出差异说明，记录 `REPLAY_MISMATCH`，不补调外部依赖

#### Scenario: 回放无业务写入

- **WHEN** 完成一次静态回放
- **THEN** 审批单、判定、Agent 运行、行动草稿与人工复核记录均保持不变

### Requirement: 信息最小化

Trace 与回放材料 SHALL 只保留判定与审计所需字段，MUST NOT 包含密钥、令牌、完整敏感数据或无关个人信息。

#### Scenario: 脱敏检查

- **WHEN** 检查一份已保存的 Trace
- **THEN** 不含密钥、令牌与完整敏感字段

#### Scenario: 回放材料最小化

- **WHEN** 导出一次回放所需的材料
- **THEN** 仅包含输入快照、版本快照、Trace 与差异报告所需字段
