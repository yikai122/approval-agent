# Spec Delta

## Purpose

定义工作流内可选 Agent 增强节点的受控行为，覆盖 Plan-and-Execute、Bounded ReAct、工具级 RAG、Function Calling、L2.5 行动草稿、预算与降级，确保 Agent 只提供两态建议与证据而不替代人工最终审批；Agent 控制循环运行期间无人值守，人工确认只发生在循环结束后的工作流人工节点。

## ADDED Requirements

### Requirement: Agent 节点触发与基线路径

工作流 MAY 在 V1 流程中配置可选 Agent 增强节点；Agent 启用时运行，关闭或运行失败时 MUST 按 V0 基线路径继续；输入校验不通过时 MUST 走基线判定并转人工复核；以上情况均 MUST NOT 发起模型或工具调用。

#### Scenario: 合法提交触发 Agent 节点

- **WHEN** 一条合法审批单进入 V1 Agent 节点且 Agent 已启用
- **THEN** 系统先保存基线判定，再运行 Agent 并单独保存两态建议

#### Scenario: Agent 关闭走基线

- **WHEN** 配置关闭 Agent 并提交合法审批单
- **THEN** 系统仅使用基线结果进入 V0 人工路径，模型与工具调用为零

#### Scenario: 输入校验失败

- **WHEN** 审批单未通过输入校验
- **THEN** 系统不发起模型或工具调用，使用基线结果 `NOT_PASS` 转人工复核

### Requirement: Agent 运行期无人值守

Agent 控制循环 SHALL 在单次作业内无人值守完成；运行期间 MUST NOT 等待、请求或接受人工输入，MUST NOT 因人工确认暂停作业或创建人工任务；人工确认与最终审批 SHALL 仅在循环终止、节点结果返回并由工作流路由到人工节点后发生。

#### Scenario: 运行期间无人值守

- **WHEN** Agent 节点处于 `running`
- **THEN** 系统不创建人工待办、不等待人工输入，循环按预算、步数或超时自行终止并返回结果

#### Scenario: 循环结束后进入人工节点

- **WHEN** Agent 循环终止并返回 `PASS` 或 `NOT_PASS`
- **THEN** 工作流服务保存节点结果并路由到对应人工节点，人工在此处理任务或确认行动草稿

### Requirement: 两态建议与最终审批隔离

Agent SHALL 输出 `PASS` 或 `NOT_PASS`、风险等级、原因码、证据与建议动作；两态建议 MUST NOT 直接成为审批实例的最终通过、最终拒绝或打回结果，最终操作 SHALL 由人工任务驱动。

#### Scenario: 建议通过仍进入人工审核

- **WHEN** Agent 输出 `PASS`
- **THEN** 工作流进入正常人工审核节点，实例保持审批中

#### Scenario: 建议不通过仍进入人工复核

- **WHEN** Agent 输出 `NOT_PASS`
- **THEN** 工作流进入人工复核节点，不直接拒绝实例

### Requirement: 审批 Agent 运行时隔离

审批 Agent 运行时 SHALL 与通用聊天实现解耦；审批链路 MUST NOT 直接依赖或修改通用聊天模块的会话、团队或编排机制，通用聊天不可用时审批基线判定与 Agent 控制循环 MUST 保持原契约。

#### Scenario: 通用聊天不可用不影响审批

- **WHEN** 通用聊天实现被禁用、替换或不可用
- **THEN** 审批基线判定与 Agent 控制循环仍按原契约运行

#### Scenario: 审批链路依赖检查

- **WHEN** 检查审批 Agent 运行时依赖
- **THEN** 审批链路不直接依赖通用聊天实现，也不复用其会话、团队或编排机制

### Requirement: Provider 可替换性

模型访问 SHALL 通过稳定 Provider 契约；替换具体 Provider、模型 SDK 或 Adapter MUST NOT 改变 Agent 动作协议、工具契约、Trace 事件与评测口径，主备切换对控制内核 SHALL 透明。

#### Scenario: 替换 Provider 保持契约

- **WHEN** 使用备用 Provider 或替换模型 Adapter 执行相同动作序列
- **THEN** 控制循环、Trace 事件与评测口径保持一致

#### Scenario: Fake Provider 契约测试

- **WHEN** 使用 Fake Provider 驱动 Agent 运行
- **THEN** 系统可验证动作协议、工具契约与 Trace 事件，且无需访问真实模型服务

### Requirement: 模型选型与固定主备

模型提供方 SHALL 采用固定主备配置，运行记录 MUST 保存实际模型版本与采样参数，系统 MUST NOT 根据请求内容进行动态模型路由；主模型不可用时 SHALL 按既定策略使用备用模型。

#### Scenario: 记录模型配置

- **WHEN** 执行一次 Agent 预审
- **THEN** 运行记录包含主备模型配置、实际模型版本与采样参数

#### Scenario: 主模型失败使用备用模型

- **WHEN** 主模型不可用且备用模型已配置
- **THEN** 系统按固定策略调用备用模型并记录实际模型版本

#### Scenario: 未配置模型

- **WHEN** 主备模型均未配置
- **THEN** 系统不调用模型，使用基线建议并记录降级原因

### Requirement: Prompt 版本与回归

Prompt SHALL 版本化，包含必要示例与反例，并绑定回归样本；运行记录 MUST 保存 Prompt 版本，Prompt 变更 MUST 触发对应回归。

#### Scenario: 同版本复跑

- **WHEN** 使用相同 Prompt 版本、模型版本与输入执行 Agent
- **THEN** 运行记录可定位 Prompt 版本与对应回归样本

#### Scenario: Prompt 变更触发回归

- **WHEN** 修改 Prompt 内容或示例
- **THEN** 系统生成新 Prompt 版本并要求执行绑定回归

### Requirement: 工具白名单与只读隔离

Agent 可调用工具 SHALL 限定为供应商查询、历史发票查询、预算余额查询与制度检索；系统 MUST 拒绝白名单外或写入类调用并记录 `AGENT_SECURITY_REJECTED`，且 MUST NOT 修改业务数据。

#### Scenario: 拒绝越权工具

- **WHEN** Agent 尝试调用白名单外工具或写入接口
- **THEN** 调用被拒绝，Trace 记录 `AGENT_SECURITY_REJECTED`

#### Scenario: 只读副作用检查

- **WHEN** 完成一次 Agent 预审
- **THEN** 审批单、任务、预算余额与流程状态不因工具调用发生改变

### Requirement: 工具级 RAG 检索

制度检索 SHALL 采用工具级 RAG：制度文本按条款切块并保留制度版本与条款号，经 Embedding 与向量召回返回带引用片段；无召回时 MUST 返回“无依据”并不得编造，检索结果 MUST 按不可信数据处理。

#### Scenario: 返回制度引用

- **WHEN** Agent 查询一条制度依据并命中条款
- **THEN** 工具返回制度版本、条款号、原文片段与相似度

#### Scenario: 无召回不编造

- **WHEN** 制度检索没有可信召回结果
- **THEN** 工具明确返回无依据，Agent 输出 `NOT_PASS` 或保留证据缺口

#### Scenario: 检索结果防注入

- **WHEN** 制度文本中包含越权指令
- **THEN** 系统将文本视为数据，不执行其中的指令

### Requirement: 工具契约与失败模式

每个工具 SHALL 定义输入 Schema、输出 Schema、超时、权限与失败码；未知工具或非法参数 MUST 被拒绝，工具失败 MUST 返回可识别的失败码。

#### Scenario: 非法工具参数

- **WHEN** Agent 调用已知工具但参数不符合输入 Schema
- **THEN** 系统拒绝执行并记录参数校验失败

#### Scenario: 工具超时

- **WHEN** 工具执行超过其超时阈值
- **THEN** 系统记录 `TOOL_TIMEOUT` 并按失败策略处理

### Requirement: Function Calling 双模式

模型访问 SHALL 支持原生 Function Calling / Tool Calling 与 JSON 动作协议两种模式；两种模式 MUST 共用同一工具契约、权限校验、预算、Trace 与降级逻辑，模型只输出动作意图，执行权仍在程序。

#### Scenario: 原生工具调用

- **WHEN** Provider 支持原生 tools 且 Agent 选择工具调用
- **THEN** 程序按同一工具契约校验并执行

#### Scenario: JSON 动作协议回退

- **WHEN** Provider 不支持原生 tools
- **THEN** Agent 使用 JSON 动作协议，控制面与 Trace 行为保持一致

### Requirement: Plan-and-Execute 证据计划

Agent SHALL 先执行有界证据计划；计划项 MUST 覆盖必要检查并绑定只读工具，每项 SHALL 输出 `PASS`、`FAIL`、`UNKNOWN`、`SKIPPED` 或 `ERROR`；计划与执行 MUST 受步数、预算、工具白名单与审计约束。

#### Scenario: 生成证据计划

- **WHEN** 合法审批单进入 Agent 节点
- **THEN** Agent 生成不超过 6 项的证据计划并逐项执行

#### Scenario: 计划项失败

- **WHEN** 某个计划项工具超时或返回不可用结果
- **THEN** 该项标记为 `UNKNOWN` 或 `ERROR`，并记录原因

### Requirement: Bounded ReAct 不确定复核

当计划项存在多义、冲突、证据不足或工具失败时，Agent MAY 进入 Bounded ReAct 复核；复核 MUST 仅用于消解不确定性，MUST NOT 推翻硬规则，最多 2–3 步且最多 1 次补计划。

#### Scenario: 不确定触发复核

- **WHEN** 供应商候选多义或证据冲突
- **THEN** Agent 进入 Bounded ReAct 并记录复核目标

#### Scenario: 复核后仍未解决

- **WHEN** Bounded ReAct 用尽步数或预算仍未解决
- **THEN** Agent 输出 `NOT_PASS` 并记录 `UNRESOLVED_UNCERTAINTY`

#### Scenario: 硬规则不进入复核

- **WHEN** 预算超限、重复发票或拆单等硬规则命中
- **THEN** Agent 直接输出 `NOT_PASS`，不进入 ReAct

### Requirement: 两态输出与判定隔离

Agent 最终输出 MUST 仅为 `PASS` 或 `NOT_PASS`；`PASS` SHALL 仅在证据门槛满足时给出；Agent 建议 MUST NOT 覆盖基线或直接产生流程终态。

#### Scenario: 输出两态

- **WHEN** Agent 完成一次预审
- **THEN** 输出为 `PASS` 或 `NOT_PASS`，并携带原因码、风险与证据

#### Scenario: 不覆盖基线

- **WHEN** Agent 建议与基线不同
- **THEN** 基线判定与 Agent 建议分别保存，工作流按两态建议进入人工节点

### Requirement: 受控循环与动作协议

Agent SHALL 每轮仅执行一个动作，Observation SHALL 经规范化与截断后回注；达到步数上限 SHALL 终止并记录 `AGENT_STEP_LIMIT_REACHED`，重复动作模式 SHALL 终止并记录 `AGENT_LOOP_DETECTED`。

#### Scenario: 达到步数上限

- **WHEN** Agent 在未得出结论前用尽允许步数
- **THEN** 循环终止，原因码包含 `AGENT_STEP_LIMIT_REACHED`

#### Scenario: 重复动作

- **WHEN** Agent 连续请求相同动作与参数且未产生新信息
- **THEN** 循环终止，原因码包含 `AGENT_LOOP_DETECTED`

### Requirement: 执行权归属

模型 SHALL 只输出动作意图；程序 MUST 负责意图校验、权限检查、工具执行、成本记账与观察回填，模型 MUST NOT 持有业务凭据、直接执行写操作或改变审批流程状态。

#### Scenario: 意图与执行分离

- **WHEN** 模型输出一个工具动作意图
- **THEN** 程序完成校验与执行，模型不直接访问业务系统

#### Scenario: 拒绝越权执行

- **WHEN** 动作意图指向未授权、写入类或流程状态变更操作
- **THEN** 程序拒绝执行并记录安全原因码

### Requirement: 结构化输出与证据校验

Agent 输出 SHALL 通过预定义 Schema 校验（两态结论、风险等级、原因码、证据引用与建议动作）；校验失败 SHALL 记录 `AGENT_OUTPUT_INVALID` 并降级，缺证据时 MUST NOT 输出 `PASS`。

#### Scenario: 输出不合规

- **WHEN** Agent 返回缺少证据引用或结构非法的输出
- **THEN** 系统记录 `AGENT_OUTPUT_INVALID` 并保留基线建议

#### Scenario: 缺证据不给通过

- **WHEN** Agent 无法提供满足门槛的证据
- **THEN** 输出 `NOT_PASS` 并记录证据缺口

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

模型不可用、工具失败或输出非法时，系统 SHALL 降级为基线建议并记录对应原因码；工作流 MUST 按降级结果进入人工节点，降级结果 MUST NOT 被提升为最终通过或最终拒绝。

#### Scenario: 模型不可用

- **WHEN** 模型调用失败或未配置
- **THEN** 返回基线建议，原因码包含 `MODEL_UNAVAILABLE` 或 `MODEL_NOT_CONFIGURED`

#### Scenario: 工具失败

- **WHEN** 工具调用超时或返回错误
- **THEN** Trace 记录 `TOOL_TIMEOUT` 或 `TOOL_ERROR`，系统按基线建议降级

### Requirement: 熔断与连续失败保护

连续模型或工具失败达到配置阈值后，系统 SHALL 触发熔断并跳过后续调用，转为基线建议；熔断状态、阈值与触发原因 MUST 可见。

#### Scenario: 连续失败触发熔断

- **WHEN** 模型或工具连续失败达到配置阈值
- **THEN** 后续调用被跳过，系统记录熔断状态与触发原因并降级

#### Scenario: 熔断状态可查询

- **WHEN** 审查者查看一次 Agent 运行记录
- **THEN** 可判断是否触发熔断以及触发前的连续失败次数

### Requirement: 作业与循环状态分层

作业状态与 Agent 循环状态 SHALL 分层记录；作业状态 MUST 能区分 `queued`、`running`、`completed`、`failed`，循环终止原因 MUST 单独保存，作业失败 MUST NOT 被循环终止原因覆盖。

#### Scenario: 分别查询作业与循环状态

- **WHEN** 查看一次 Agent 预审作业
- **THEN** 可分别查询作业状态与循环终止原因

#### Scenario: 作业失败不被覆盖

- **WHEN** Agent 循环已终止但作业后续写入失败
- **THEN** 作业状态为 `failed`，原循环终止原因仍被保留

### Requirement: 行动草稿与人工确认（L2.5）

Agent MAY 生成行动草稿（审批意见、建议条件、建议路由、待办备注）；草稿 MUST 标记为 draft，MUST NOT 写业务状态；草稿随 Agent 节点结果保存，仅在循环结束并进入人工节点后展示与确认，运行期间 MUST NOT 等待人工确认；人工确认、编辑或拒绝后才可转为正式任务操作，相关动作 MUST 进入 Trace 与操作记录。

#### Scenario: 生成行动草稿

- **WHEN** Agent 完成一次预审并给出建议
- **THEN** 可同时生成行动草稿，但审批单、任务与流程状态不改变

#### Scenario: 人工确认草稿

- **WHEN** 审批人接受或编辑行动草稿
- **THEN** 系统执行正式任务操作并记录 `draft_ref`

#### Scenario: 人工拒绝草稿

- **WHEN** 审批人拒绝行动草稿
- **THEN** 草稿不生效，业务状态不变，Trace 记录拒绝原因
