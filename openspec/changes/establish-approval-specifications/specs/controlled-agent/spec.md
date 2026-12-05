# Spec Delta

## Purpose

定义边界审批单的受控 Agent 增强方式，覆盖运行时隔离、模型与提示词版本、工具边界、上下文与成本控制、熔断降级和状态分层，确保 Agent 只补充证据而不替代判定内核。

## ADDED Requirements

### Requirement: 仅边界单增强

Agent SHALL 仅对基线结论为 `MANUAL_REVIEW` 的审批单运行；当 Agent 未启用或基线结论为 `AUTO_APPROVE`、`REJECT` 时，系统 MUST NOT 发起任何模型或工具调用。

#### Scenario: 非边界单不调用

- **WHEN** 审批单基线结论为 `REJECT`
- **THEN** 系统不产生模型调用或工具调用

#### Scenario: Agent 关闭

- **WHEN** 配置关闭 Agent 增强并提交边界单
- **THEN** 系统按基线结论返回，调用次数为零

### Requirement: 审批 Agent 运行时隔离

审批 Agent 运行时 SHALL 与通用聊天实现解耦；审批链路 MUST NOT 直接依赖通用聊天实现的会话、团队或编排机制，MUST NOT 复用或修改通用聊天模块。通用聊天关闭、替换或不可用时，审批基线判定与受控 Agent 控制循环 MUST 保持原契约。

#### Scenario: 通用聊天不可用不影响审批

- **WHEN** 通用聊天实现被禁用、替换或不可用
- **THEN** 审批基线判定与受控 Agent 控制循环仍按原契约运行

#### Scenario: 审批链路依赖检查

- **WHEN** 检查审批 Agent 运行时依赖
- **THEN** 审批链路不直接依赖通用聊天实现，也不复用其会话、团队或编排机制

### Requirement: Provider 可替换性

模型访问 SHALL 通过稳定 Provider 契约；替换具体 Provider、模型 SDK 或 Adapter MUST NOT 改变 Agent 动作协议、工具契约、Trace 事件与评测口径，主备切换对控制内核 SHALL 透明。

#### Scenario: 替换 Provider 保持契约

- **WHEN** 使用备用 Provider 或替换模型 Adapter 执行相同动作序列
- **THEN** 控制循环、Trace 事件与评测口径保持一致

#### Scenario: Fake Provider 契约测试

- **WHEN** 使用 Fake Provider 驱动受控 Agent 运行
- **THEN** 系统可验证动作协议、工具契约与 Trace 事件，且无需访问真实模型服务

### Requirement: 模型选型与固定主备

模型提供方 SHALL 采用固定主备配置，运行记录 MUST 保存实际模型版本与采样参数，系统 MUST NOT 根据请求内容进行动态模型路由；主模型不可用时 SHALL 按既定策略使用备用模型。

#### Scenario: 记录模型配置

- **WHEN** 执行一次 Agent 增强
- **THEN** 运行记录包含主备模型配置、实际模型版本与采样参数

#### Scenario: 主模型失败使用备用模型

- **WHEN** 主模型不可用且备用模型已配置
- **THEN** 系统按固定策略调用备用模型并记录实际模型版本

#### Scenario: 未配置模型

- **WHEN** 主备模型均未配置
- **THEN** 系统不调用模型并降级为基线结论

### Requirement: Prompt 版本与回归

Prompt SHALL 版本化，包含必要示例与反例，并绑定回归样本；运行记录 MUST 保存 Prompt 版本，Prompt 变更 MUST 触发对应回归。

#### Scenario: 同版本复跑

- **WHEN** 使用相同 Prompt 版本、模型版本与输入执行 Agent
- **THEN** 运行记录可定位 Prompt 版本与对应回归样本

#### Scenario: Prompt 变更触发回归

- **WHEN** 修改 Prompt 内容或示例
- **THEN** 系统生成新 Prompt 版本并要求执行绑定回归

### Requirement: 工具白名单与只读隔离

Agent 可调用的工具 SHALL 限定为供应商查询、历史发票查询、预算余额查询与制度文本检索；系统 MUST 拒绝白名单外或写入类调用，并记录原因码 `AGENT_SECURITY_REJECTED`，且 MUST NOT 修改业务数据。

#### Scenario: 拒绝越权工具

- **WHEN** Agent 尝试调用白名单外的工具或写入接口
- **THEN** 调用被拒绝，Trace 记录 `AGENT_SECURITY_REJECTED`

#### Scenario: 只读副作用检查

- **WHEN** 完成一次 Agent 增强
- **THEN** 业务数据与预算余额保持不变

### Requirement: 工具契约与失败模式

每个工具 SHALL 定义输入 Schema、输出 Schema、超时、权限与失败码；未知工具或非法参数 MUST 被拒绝，工具失败 MUST 返回可识别的失败码。

#### Scenario: 非法工具参数

- **WHEN** Agent 调用已知工具但参数不符合输入 Schema
- **THEN** 系统拒绝执行并记录参数校验失败

#### Scenario: 工具超时

- **WHEN** 工具执行超过其超时阈值
- **THEN** 系统记录 `TOOL_TIMEOUT` 并按失败策略处理

### Requirement: 受控循环与动作协议

Agent SHALL 每轮仅执行一个动作，Observation SHALL 经规范化与截断后回注；达到步数上限 SHALL 终止并记录 `AGENT_STEP_LIMIT_REACHED`，重复动作模式 SHALL 终止并记录 `AGENT_LOOP_DETECTED`。

#### Scenario: 达到步数上限

- **WHEN** Agent 在未得出结论前用尽允许步数
- **THEN** 循环终止，原因码包含 `AGENT_STEP_LIMIT_REACHED`

#### Scenario: 重复动作

- **WHEN** Agent 连续请求相同动作与参数且未产生新信息
- **THEN** 循环终止，原因码包含 `AGENT_LOOP_DETECTED`

### Requirement: 执行权归属

模型 SHALL 只输出动作意图；程序 MUST 负责意图校验、权限检查、工具执行、成本记账与观察回填，模型 MUST NOT 持有业务凭据或直接执行写操作。

#### Scenario: 意图与执行分离

- **WHEN** 模型输出一个工具动作意图
- **THEN** 程序完成校验与执行，模型不直接访问业务系统

#### Scenario: 拒绝越权执行

- **WHEN** 动作意图指向未授权或写入类操作
- **THEN** 程序拒绝执行并记录安全原因码

### Requirement: 结构化输出与判定隔离

Agent 输出 SHALL 通过预定义 Schema 校验（建议结论、理由与证据引用）；校验失败 SHALL 记录 `AGENT_OUTPUT_INVALID` 并降级；Agent 结论 MUST NOT 覆盖基线判定或直接产生 `AUTO_APPROVE`。

#### Scenario: 输出不合规

- **WHEN** Agent 返回缺少证据引用或结构非法的输出
- **THEN** 系统记录 `AGENT_OUTPUT_INVALID` 并保留基线结论

#### Scenario: Agent 建议不改变基线

- **WHEN** Agent 给出与基线不同的建议
- **THEN** 最终结论仍按判定规则记录，Agent 建议单独展示

### Requirement: 上下文窗口管理

候选与 Observation MUST 纳入上下文窗口预算；裁剪 SHALL 保持动作与观察配对，单项内容超窗时系统 SHALL 终止或降级，并记录对应原因。

#### Scenario: 观察结果截断

- **WHEN** 工具 Observation 超过上下文预算但可在保留关键字段后容纳
- **THEN** 系统规范化截断后回注，并保留动作与观察的对应关系

#### Scenario: 单项内容超窗

- **WHEN** 单个候选或 Observation 无法在窗口预算内容纳
- **THEN** 系统终止或降级，并记录上下文超限原因

### Requirement: 预算、超时与终止

系统 SHALL 为 Agent 运行设置步数、时长、Token 与成本预算；任一预算耗尽 SHALL 终止并记录 `AGENT_BUDGET_EXHAUSTED` 或 `AGENT_TIMEOUT`，终止原因 SHALL 在结果与 Trace 中可见。

#### Scenario: 预算耗尽

- **WHEN** Agent 运行消耗达到成本预算上限
- **THEN** 运行终止，结果记录 `AGENT_BUDGET_EXHAUSTED` 与已用量

#### Scenario: 超时

- **WHEN** Agent 运行超过时长上限
- **THEN** 运行终止，结果记录 `AGENT_TIMEOUT`

### Requirement: 成本计量与未知用量

系统 SHALL 在模型与工具调用点记录 Token、价格版本、成本、预算预留与未知用量；未知用量 MUST 保留预留额，崩溃前已发生成本 MUST 计入成本账本。

#### Scenario: 已知用量记账

- **WHEN** 一次模型调用返回 Token 用量
- **THEN** 成本账本记录 Token、价格版本、成本与预算预留

#### Scenario: 未知用量保留预留

- **WHEN** 模型调用未返回可用 Token 用量
- **THEN** 成本账本将用量标记为未知并保留对应预算预留

#### Scenario: 崩溃前成本计入

- **WHEN** Agent 进程在调用后、结果写回前异常终止
- **THEN** 成本账本仍计入已发生调用成本或保留其预留额

### Requirement: 失败降级

模型不可用、工具失败或输出非法时，系统 SHALL 降级为基线结论并记录对应原因码；降级结果 MUST NOT 被提升为 `AUTO_APPROVE`。

#### Scenario: 模型不可用

- **WHEN** 模型调用失败或未配置
- **THEN** 返回基线结论，原因码包含 `MODEL_UNAVAILABLE` 或 `MODEL_NOT_CONFIGURED`

#### Scenario: 工具失败

- **WHEN** 工具调用超时或返回错误
- **THEN** Trace 记录 `TOOL_TIMEOUT` 或 `TOOL_ERROR`，系统按基线结论降级

### Requirement: 熔断与连续失败保护

连续模型或工具失败达到配置阈值后，系统 SHALL 触发熔断并跳过后续调用，转为基线结论；熔断状态、阈值与触发原因 MUST 可见。

#### Scenario: 连续失败触发熔断

- **WHEN** 模型或工具连续失败达到配置阈值
- **THEN** 后续调用被跳过，系统记录熔断状态与触发原因并降级

#### Scenario: 熔断状态可查询

- **WHEN** 审查者查看一次 Agent 运行记录
- **THEN** 可判断是否触发熔断以及触发前的连续失败次数

### Requirement: 作业与循环状态分层

作业状态与 Agent 循环状态 SHALL 分层记录；作业状态 MUST 能区分 `queued`、`running`、`completed`、`failed`，循环终止原因 MUST 单独保存，作业失败 MUST NOT 被循环终止原因覆盖。

#### Scenario: 分别查询作业与循环状态

- **WHEN** 查看一次 Agent 增强作业
- **THEN** 可分别查询作业状态与循环终止原因

#### Scenario: 作业失败不被覆盖

- **WHEN** Agent 循环已终止但作业后续写入失败
- **THEN** 作业状态为 `failed`，原循环终止原因仍被保留
