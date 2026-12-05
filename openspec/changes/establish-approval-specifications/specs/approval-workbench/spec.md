# Spec Delta

## Purpose

定义审批工作台的认证、提交、作业状态、证据展示、人工复核、失败排障与演示边界，使演示与审核共用同一条受控链路。

## ADDED Requirements

### Requirement: 复用脚手架认证与响应信封

所有工作台接口 SHALL 复用脚手架认证与 RBAC 机制，并返回统一响应信封；未认证请求 SHALL 被拒绝访问，无权限操作 SHALL 返回权限错误。

#### Scenario: 未登录访问

- **WHEN** 未认证用户请求审批列表或详情
- **THEN** 请求被拒绝，前端停留在权限提示态

#### Scenario: 无权限复核

- **WHEN** 无复核权限的用户提交人工结论
- **THEN** 后端返回权限错误，记录未变更

### Requirement: 单条提交与幂等

系统 SHALL 支持提交单条审批单并返回作业标识；相同幂等键重复提交 MUST 返回同一作业而不重复判定或重复计费。

#### Scenario: 提交单条审批单

- **WHEN** 用户提交一条合法审批单
- **THEN** 系统返回作业标识并创建对应作业

#### Scenario: 幂等重复提交

- **WHEN** 用户使用相同幂等键再次提交
- **THEN** 返回原作业标识，不产生重复判定记录

### Requirement: 作业状态

作业状态 SHALL 包含 `queued`、`running`、`completed`、`failed`，页面 SHALL 能刷新查看；状态变化 MUST 保留时间与失败原因（如有）。

#### Scenario: 提交到完成

- **WHEN** 一条审批单作业开始执行并完成
- **THEN** 作业状态经 `queued`、`running` 到达 `completed`

#### Scenario: 作业失败

- **WHEN** 作业执行失败
- **THEN** 作业状态为 `failed`，并保留失败阶段与原因

### Requirement: 结论与证据展示

结果页 SHALL 展示三档结论、原因码、规则命中、供应商候选、金额与预算上下文及 Trace 入口；展示内容 MUST 来自后端判定记录。

#### Scenario: 展示拒绝原因

- **WHEN** 用户打开 `BUDGET_EXCEEDED` 的结果页
- **THEN** 页面展示申请金额、可用余额与对应规则命中

#### Scenario: 展示版本与 Trace

- **WHEN** 用户打开一条已完成判定详情
- **THEN** 页面展示适用版本并可进入对应 Trace

### Requirement: Agent 增强结果展示

经过 Agent 增强时，结果页 SHALL 同时展示基线结论、Agent 建议与终止原因，且 MUST NOT 将 Agent 建议呈现为已覆盖基线的最终判定。

#### Scenario: 展示 Agent 差异

- **WHEN** 边界单经 Agent 增强
- **THEN** 页面分区展示基线结论、Agent 建议与终止原因

#### Scenario: Agent 建议不覆盖基线

- **WHEN** Agent 建议与基线结论不同
- **THEN** 页面仍明确区分系统判定与 Agent 建议

### Requirement: 页面状态完整

工作台 SHALL 提供加载、空数据、错误与重试、成功与无权限五类状态；错误状态 SHALL 提供重试入口。

#### Scenario: 接口失败重试

- **WHEN** 列表请求失败
- **THEN** 页面显示错误态与重试入口，重试成功后展示数据

#### Scenario: 空数据状态

- **WHEN** 当前账号没有可查看的审批记录
- **THEN** 页面展示空状态而不显示错误

### Requirement: Web 不承载判定逻辑

工作台 SHALL 只负责提交与展示，MUST NOT 在浏览器端执行规则判定或修改结论；页面展示的结论 SHALL 来自后端同一判定链路。

#### Scenario: 页面结论与后端一致

- **WHEN** 对比页面展示与后端判定记录
- **THEN** 结论、原因码与版本信息一致

#### Scenario: 浏览器不执行规则

- **WHEN** 检查前端提交与展示链路
- **THEN** 前端未实现限额、预算、重复发票或拆单判定逻辑

### Requirement: 限流与预算分离

系统 SHALL 将并发限流与费用预算分离配置、分离记账；限流失败与预算耗尽 MUST 返回不同原因，限流失败 SHALL 返回 HTTP 429。

#### Scenario: 触发并发限流

- **WHEN** 请求超过配置的并发限制
- **THEN** 系统返回 HTTP 429 与限流原因，不消耗费用预算

#### Scenario: 触发费用预算

- **WHEN** 可用费用预算不足
- **THEN** 系统返回预算耗尽原因，且原因与并发限流可区分

### Requirement: 结论变更可见性

人工复核改变当前生效结论时，结果页 SHALL 展示原结论、当前结论、复核人、时间与备注，并 MUST NOT 隐藏或覆盖原判定历史。

#### Scenario: 人工改判可见

- **WHEN** 复核人将 `MANUAL_REVIEW` 改为其他结论
- **THEN** 页面展示原结论、当前结论、复核人、时间与备注

#### Scenario: 历史结论仍可查询

- **WHEN** 查看一条已人工改判的审批单
- **THEN** 原基线结论与人工复核记录均可查询

### Requirement: 演示账号权限最小化

演示账号 SHALL 单独发放并仅授予演示所需权限，MUST NOT 公开通用默认密码；权限清单与账号发放记录 MUST 可查。

#### Scenario: 演示账号权限受限

- **WHEN** 使用演示账号访问非演示必需功能
- **THEN** 后端拒绝访问并返回权限错误

#### Scenario: 账号发放可追溯

- **WHEN** 管理员查看演示账号清单
- **THEN** 可查账号用途、权限范围与发放记录，且不含公开通用默认密码

### Requirement: 作业失败排障

失败作业 SHALL 展示失败阶段、失败原因、Trace 入口与可执行的排障指引；排障信息 MUST NOT 包含密钥或敏感字段。

#### Scenario: 查看失败作业

- **WHEN** 用户打开一条 `failed` 作业
- **THEN** 页面展示失败阶段、原因、Trace 入口与排障指引

#### Scenario: 失败信息脱敏

- **WHEN** 输出失败排障信息
- **THEN** 不包含密钥、令牌或完整敏感字段

### Requirement: 零准备演示

系统 SHALL 提供零准备演示路径：用户登录后一分钟内可提交预置样例，并看到 `AUTO_APPROVE`、`MANUAL_REVIEW`、`REJECT` 三类结论及其证据。

#### Scenario: 完成三类结论演示

- **WHEN** 用户登录后依次提交三类预置样例
- **THEN** 一分钟内可看到三档结论、原因码与证据，无需手工准备数据

#### Scenario: 演示路径权限最小化

- **WHEN** 演示账号执行零准备演示
- **THEN** 仅需演示所需权限即可完成提交与查看

### Requirement: 人工复核双记录

具备权限的复核人 SHALL 能对 `MANUAL_REVIEW` 提交人工结论与备注；系统 SHALL 单独保存人工记录，MUST NOT 覆盖基线或 Agent 记录。

#### Scenario: 保存人工结论

- **WHEN** 复核人提交人工结论与备注
- **THEN** 页面同时可见人工记录、基线结论与 Agent 建议（如有）

#### Scenario: 保留三方原始记录

- **WHEN** 查询一条已人工复核的边界单
- **THEN** 基线判定、Agent 建议与人工复核记录均可独立查询
