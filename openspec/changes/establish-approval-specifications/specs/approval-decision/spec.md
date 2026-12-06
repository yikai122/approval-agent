# Spec Delta

## Purpose

定义审批单从输入校验到两态预审建议的确定性判定行为、规则版本与原因码契约，作为工作流路由与人工复核的可复现、可审计基线。

## ADDED Requirements

### Requirement: 输入校验

系统 SHALL 在判定前校验审批单类型、必填字段与取值合法性；校验不通过时 MUST 输出 `NOT_PASS` 并携带 `INPUT_INVALID`，MUST NOT 输出 `PASS`。

#### Scenario: 关键字段缺失

- **WHEN** 审批单缺少发票号或供应商名称
- **THEN** 预审建议为 `NOT_PASS`，原因码包含 `INPUT_INVALID`

#### Scenario: 非法取值

- **WHEN** 审批单金额为负数或币种无法识别
- **THEN** 预审建议为 `NOT_PASS`，原因码包含 `INPUT_INVALID`

### Requirement: 供应商归一化与候选匹配

系统 SHALL 对供应商名称做归一化后召回候选；无可信候选时 MUST 输出 `NOT_PASS` 并携带 `VENDOR_NOT_FOUND`，候选多义时 MUST 携带 `VENDOR_AMBIGUOUS`。

#### Scenario: 名称变体命中唯一供应商

- **WHEN** 审批单供应商名称为常见变体且仅匹配一个候选
- **THEN** 候选列表包含该供应商，判定继续执行

#### Scenario: 未找到候选

- **WHEN** 归一化后没有可信供应商候选
- **THEN** 预审建议为 `NOT_PASS`，原因码包含 `VENDOR_NOT_FOUND`

#### Scenario: 候选多义

- **WHEN** 归一化后匹配到多个难以区分的供应商候选
- **THEN** 预审建议为 `NOT_PASS`，原因码包含 `VENDOR_AMBIGUOUS`

### Requirement: 金额与授权限额

系统 SHALL 按审批类型与金额区间执行授权限额校验；金额超过适用限额时 MUST 输出 `NOT_PASS` 并携带 `AMOUNT_OVER_LIMIT`，金额等于限额时 SHALL 视为未超限。

#### Scenario: 超过限额

- **WHEN** 采购申请金额高于其授权限额
- **THEN** 预审建议为 `NOT_PASS`，原因码包含 `AMOUNT_OVER_LIMIT`

#### Scenario: 恰好等于限额

- **WHEN** 审批单金额等于适用限额且其他必检项通过
- **THEN** 预审建议不因限额原因变为 `NOT_PASS`

### Requirement: 预算余额校验

系统 SHALL 校验申请金额与所属部门可用预算余额；超出余额时 MUST 输出 `NOT_PASS` 并携带 `BUDGET_EXCEEDED`，余额不足属于硬规则失败。

#### Scenario: 超出部门预算

- **WHEN** 申请金额大于部门当前可用预算余额
- **THEN** 预审建议为 `NOT_PASS`，原因码包含 `BUDGET_EXCEEDED`

#### Scenario: 恰好等于余额

- **WHEN** 申请金额等于部门可用预算余额
- **THEN** 预审建议不因预算原因变为 `NOT_PASS`

### Requirement: 重复发票检测

系统 SHALL 按发票标识与供应商、金额、日期的组合检测重复发票；确认重复时 MUST 输出 `NOT_PASS` 并携带 `DUPLICATE_INVOICE`。

#### Scenario: 重复发票

- **WHEN** 审批单引用的发票标识与历史已通过发票相同
- **THEN** 预审建议为 `NOT_PASS`，原因码包含 `DUPLICATE_INVOICE`

#### Scenario: 组合条件区分非重复发票

- **WHEN** 不同供应商使用相同发票标识但金额与日期组合不构成重复
- **THEN** 预审建议不因重复发票原因变为 `NOT_PASS`

### Requirement: 拆单检测

系统 SHALL 检测同一供应商在时间窗内多笔低于限额、合计超过限额的拆单模式；疑似拆单时 MUST 输出 `NOT_PASS` 并携带 `SPLIT_INVOICE_SUSPECTED`。

#### Scenario: 疑似拆单

- **WHEN** 同一供应商在时间窗内出现多笔低于限额且合计超过限额的申请
- **THEN** 预审建议为 `NOT_PASS`，原因码包含 `SPLIT_INVOICE_SUSPECTED`

#### Scenario: 时间窗外不构成拆单

- **WHEN** 多笔低额申请超出配置的时间窗
- **THEN** 预审建议不因拆单原因变为 `NOT_PASS`

### Requirement: 两态预审建议与原因码

每次判定 SHALL 输出 `PASS` 或 `NOT_PASS`，并至少携带一个原因码；`PASS` SHALL 仅在必检项全部通过且满足证据门槛时给出；硬规则命中 MUST 直接输出 `NOT_PASS`；相同输入与规则版本 MUST 得到相同结果。

#### Scenario: 预审建议通过

- **WHEN** 审批单通过输入校验、供应商、限额、预算、重复与拆单检查
- **THEN** 预审建议为 `PASS`，原因码包含 `EVIDENCE_SATISFIED`

#### Scenario: 硬规则优先

- **WHEN** 审批单同时触发硬规则失败与不确定项
- **THEN** 预审建议为 `NOT_PASS`，原因码保留硬规则失败项

#### Scenario: 判定可复现

- **WHEN** 使用相同输入与相同规则版本重复判定
- **THEN** 两次预审建议与原因码完全一致

### Requirement: 预审建议不改变流程终态

两态预审建议 MUST 作为工作流路由输入保存，MUST NOT 直接将审批实例变为已通过、已拒绝或已打回；流程终态 SHALL 由人工任务操作或发起人撤回产生。

#### Scenario: 通过建议不结束流程

- **WHEN** 判定结果为 `PASS`
- **THEN** 审批实例进入正常人工审核节点并保持审批中

#### Scenario: 不通过建议不直接拒签

- **WHEN** 判定结果为 `NOT_PASS`
- **THEN** 审批实例进入人工复核节点，不直接变为已拒绝

### Requirement: 判定结果持久化

系统 SHALL 保存每次判定的输入快照、规则与数据快照、规则/数据/代码版本、规则命中、供应商候选、预审建议、原因码与 Trace 标识，并能按审批单标识检索；静态回放 MUST NOT 依赖当前规则或参考数据。

#### Scenario: 检索判定记录

- **WHEN** 按审批单标识查询判定结果
- **THEN** 返回预审建议、原因码、规则命中、版本信息与 Trace 标识

#### Scenario: 历史判定不被覆盖

- **WHEN** 同一审批单产生新的判定记录
- **THEN** 原判定记录仍可按版本查询

#### Scenario: 回放使用历史快照

- **WHEN** 规则或参考数据已更新后回放历史判定
- **THEN** 系统使用判定时保存的规则与数据快照复现结果，不读取当前配置

### Requirement: 规则版本与政策引用

规则配置 SHALL 版本化且历史版本不可变；每条规则命中 MUST 关联规则版本与适用的制度文本版本，历史判定 MUST NOT 因规则或制度更新而被回写。

#### Scenario: 规则更新生成新版本

- **WHEN** 修改限额表、时间窗或证据门槛
- **THEN** 系统生成新的规则版本，旧版本保持不变

#### Scenario: 规则命中定位制度版本

- **WHEN** 查看一条规则命中记录
- **THEN** 可定位触发规则、规则版本与适用的制度文本版本

#### Scenario: 历史判定保持原版本

- **WHEN** 发布新规则或制度版本后查询历史判定
- **THEN** 历史判定仍引用原规则与制度版本
