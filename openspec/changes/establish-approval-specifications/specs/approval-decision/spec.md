# Spec Delta

## Purpose

定义审批单从输入校验到三档结论的确定性判定行为、规则版本与原因码契约，作为可复现、可审计的判定基线。

## ADDED Requirements

### Requirement: 输入校验

系统 SHALL 在判定前校验审批单的类型、必填字段与取值合法性；校验不通过的审批单 MUST NOT 得到 `AUTO_APPROVE`，结论 SHALL 为 `MANUAL_REVIEW` 或 `REJECT`，并携带原因码 `INPUT_INVALID`。

#### Scenario: 关键字段缺失

- **WHEN** 审批单缺少发票号或供应商名称
- **THEN** 结论为 `MANUAL_REVIEW`，原因码包含 `INPUT_INVALID`

#### Scenario: 非法取值

- **WHEN** 审批单金额为负数或币种无法识别
- **THEN** 结论为 `REJECT`，原因码包含 `INPUT_INVALID`

### Requirement: 供应商归一化与候选匹配

系统 SHALL 对供应商名称做归一化（大小写、标点、法人后缀与空白）后召回候选；无可信候选时 SHALL 返回 `MANUAL_REVIEW` 并携带 `VENDOR_NOT_FOUND`，候选存在多义时 SHALL 携带 `VENDOR_AMBIGUOUS`。

#### Scenario: 名称变体命中唯一供应商

- **WHEN** 审批单供应商名称为“XX 科技有限公司”的常见变体且仅匹配一个候选
- **THEN** 候选列表包含该供应商，判定继续执行

#### Scenario: 未找到候选

- **WHEN** 归一化后没有可信供应商候选
- **THEN** 结论为 `MANUAL_REVIEW`，原因码包含 `VENDOR_NOT_FOUND`

#### Scenario: 候选多义

- **WHEN** 归一化后匹配到多个难以区分的供应商候选
- **THEN** 结论为 `MANUAL_REVIEW`，原因码包含 `VENDOR_AMBIGUOUS`

### Requirement: 金额与授权限额

系统 SHALL 按审批类型与金额区间执行授权限额校验；金额超过适用限额时 SHALL 返回 `REJECT` 并携带 `AMOUNT_OVER_LIMIT`，金额等于限额时 SHALL 视为未超限。

#### Scenario: 超过限额

- **WHEN** 采购申请金额高于其授权限额
- **THEN** 结论为 `REJECT`，原因码包含 `AMOUNT_OVER_LIMIT`

#### Scenario: 恰好等于限额

- **WHEN** 审批单金额等于适用限额且其他必检项通过
- **THEN** 结论不因限额原因被拒绝

### Requirement: 预算余额校验

系统 SHALL 校验申请金额与所属部门的可用预算余额；超出余额时 SHALL 返回 `REJECT` 并携带 `BUDGET_EXCEEDED`，余额不足属于明确拒绝项而非缺证据项。

#### Scenario: 超出部门预算

- **WHEN** 申请金额大于部门当前可用预算余额
- **THEN** 结论为 `REJECT`，原因码包含 `BUDGET_EXCEEDED`

#### Scenario: 恰好等于余额

- **WHEN** 申请金额等于部门可用预算余额
- **THEN** 判定不因预算原因被拒绝

### Requirement: 重复发票检测

系统 SHALL 按发票标识与供应商、金额、日期的组合检测重复发票；确认重复时 SHALL 返回 `REJECT` 并携带 `DUPLICATE_INVOICE`。

#### Scenario: 重复发票

- **WHEN** 审批单引用的发票标识与历史已通过发票相同
- **THEN** 结论为 `REJECT`，原因码包含 `DUPLICATE_INVOICE`

#### Scenario: 组合条件区分非重复发票

- **WHEN** 不同供应商使用相同发票标识但金额与日期组合不构成重复
- **THEN** 判定不因重复发票原因被拒绝

### Requirement: 拆单检测

系统 SHALL 检测同一供应商在给定时间窗内多笔低于限额、合计超过限额的拆单模式；疑似拆单时 SHALL 返回 `MANUAL_REVIEW` 并携带 `SPLIT_INVOICE_SUSPECTED`。

#### Scenario: 疑似拆单

- **WHEN** 同一供应商在时间窗内出现多笔低于限额且合计超过限额的申请
- **THEN** 结论为 `MANUAL_REVIEW`，原因码包含 `SPLIT_INVOICE_SUSPECTED`

#### Scenario: 时间窗外不构成拆单

- **WHEN** 多笔低额申请超出配置的时间窗
- **THEN** 判定不因拆单原因被转人工

### Requirement: 三档判定与原因码

每次判定 SHALL 输出 `AUTO_APPROVE`、`MANUAL_REVIEW`、`REJECT` 之一，并至少携带一个原因码；`AUTO_APPROVE` SHALL 仅在必检项全部通过且满足证据门槛时给出；相同输入与相同规则版本 MUST 得到相同结论与原因码。

#### Scenario: 自动通过

- **WHEN** 审批单通过输入校验、供应商、限额、预算、重复与拆单检查
- **THEN** 结论为 `AUTO_APPROVE`，原因码包含 `AUTO_EVIDENCE_SATISFIED`

#### Scenario: 拒绝优先于转人工

- **WHEN** 审批单同时触发致命拒绝项与不确定项
- **THEN** 结论为 `REJECT`

#### Scenario: 判定可复现

- **WHEN** 使用相同输入与相同规则版本重复判定
- **THEN** 两次结论与原因码完全一致

### Requirement: 判定结果持久化

系统 SHALL 保存每次判定的输入、规则与数据版本、规则命中、供应商候选、结论、原因码与 Trace 标识，并能按审批单标识检索。

#### Scenario: 检索判定记录

- **WHEN** 按审批单标识查询判定结果
- **THEN** 返回结论、原因码、规则命中、版本信息与 Trace 标识

#### Scenario: 历史判定不被覆盖

- **WHEN** 同一审批单产生新的判定记录
- **THEN** 原判定记录仍可按版本查询

### Requirement: 规则版本与政策引用

规则配置 SHALL 版本化且历史版本不可变；每条规则命中 MUST 关联规则版本与适用的制度文本版本，历史结论 MUST NOT 因规则或制度更新而被回写。

#### Scenario: 规则更新生成新版本

- **WHEN** 修改限额表、时间窗或证据门槛
- **THEN** 系统生成新的规则版本，旧版本保持不变

#### Scenario: 规则命中定位制度版本

- **WHEN** 查看一条规则命中记录
- **THEN** 可定位触发规则、规则版本与适用的制度文本版本

#### Scenario: 历史结论保持原版本

- **WHEN** 发布新规则或制度版本后查询历史结论
- **THEN** 历史结论仍引用原规则与制度版本
