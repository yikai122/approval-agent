# Spec Delta

## Purpose

定义审批 Agent 的两态评测口径、分组与不确定性、策略对照、双模型比较、失败注入与迭代回归方法，使效果提升与退化可比较、可复核。

## ADDED Requirements

### Requirement: 核心指标口径

评测 SHALL 至少报告误放行率、PASS 率、NOT_PASS 率、人工复核工作量、判定准确率、P95 响应时长与单均成本；每个指标 SHALL 注明分子、分母与适用子集，预审指标 MUST NOT 被表述为最终审批通过率。

#### Scenario: 报告误放行率

- **WHEN** 完成一次留出集评测
- **THEN** 报告给出误放行率及其分子分母（`PASS` 预审建议中真值 `NOT_PASS` 的条目数）

#### Scenario: 报告两态分布

- **WHEN** 完成一次留出集评测
- **THEN** 报告给出 `PASS` 与 `NOT_PASS` 样本数及各自占比

#### Scenario: 报告人工复核工作量

- **WHEN** 完成一次留出集评测
- **THEN** 报告给出人工复核样本数、复核占比与不确定未解决数

### Requirement: 阈值扫描与错配成本

系统 SHALL 支持对 `PASS` 证据门槛进行扫描，报告误放行率与 PASS 率、NOT_PASS 复核率的对应关系；最终阈值 SHALL 记录选择依据。

#### Scenario: 阈值扫描

- **WHEN** 对证据门槛执行多档扫描
- **THEN** 报告展示各档位下的误放行率与 PASS 率，并注明选用档位及理由

#### Scenario: 体现错配成本

- **WHEN** 比较不同证据门槛
- **THEN** 报告同时体现误放行风险与转人工成本的变化

### Requirement: 同集同口径对照

基线、Plan-and-Execute、Plan + Bounded ReAct 与人工锚点 SHALL 在同一留出集版本与同一指标口径下比较；跨版本混算的结果 MUST NOT 作为对照结论。

#### Scenario: 同集对照

- **WHEN** 比较基线、Plan 与 Plan + Bounded ReAct
- **THEN** 报告使用同一数据版本并注明样本数一致

#### Scenario: 拒绝跨版本混算

- **WHEN** 对照结果来自不同数据版本或不同指标口径
- **THEN** 系统拒绝将其输出为同集对照结论

### Requirement: 策略对照与 ReAct 使用

评测 SHALL 报告各控制策略的 PASS 率、误放行率、不确定未解决率、ReAct 使用率、P95 与单均成本；ReAct 使用率 MUST 与触发原因和补查成功率一起报告。

#### Scenario: 报告策略差异

- **WHEN** 比较单步、Plan 与 Plan + Bounded ReAct
- **THEN** 报告分别列出效果、成本、时延与不确定未解决率

#### Scenario: 报告 ReAct 收益

- **WHEN** 不确定样本触发 Bounded ReAct
- **THEN** 报告记录触发原因、补查步数、是否解决与新增成本

### Requirement: 失败注入

评测 SHALL 覆盖数据缺失、工具超时、模型不可用、输出非法、预算耗尽、注入攻击与 ReAct 未解决等失败场景，并记录系统实际降级或拒绝行为。

#### Scenario: 工具超时注入

- **WHEN** 注入一次工具超时
- **THEN** 报告记录触发条件、系统行为与最终结论来源

#### Scenario: 注入攻击注入

- **WHEN** 在审批单或制度文本中注入越权指令
- **THEN** 报告记录系统拒绝、隔离或降级行为

#### Scenario: ReAct 未解决注入

- **WHEN** 注入冲突证据使 Bounded ReAct 无法得出结论
- **THEN** 报告记录 `NOT_PASS + UNRESOLVED_UNCERTAINTY` 与缺口

### Requirement: 版本化评测报告

每份评测报告 SHALL 记录数据、规则、Prompt、模型与代码版本，以及复跑命令与退出码；相同版本 MUST 可复跑得到一致结果。

#### Scenario: 复跑一致

- **WHEN** 使用报告记录的版本与命令重新评测
- **THEN** 指标在允许误差内一致，且命令与退出码被保留

#### Scenario: 定位报告版本

- **WHEN** 查看一份历史评测报告
- **THEN** 可定位对应数据、规则、Prompt、模型与代码版本

### Requirement: badcase 归因与回归

评测 SHALL 对失败样本归因到数据、规则、模型、工具、ReAct 复核或口径，并至少完成一次“假设→改动→复跑”的回归闭环；无效迭代的记录 MUST 保留。

#### Scenario: 回归闭环

- **WHEN** 针对一类 badcase 修改规则或策略并复跑
- **THEN** 报告展示修改前后的同集差异与是否保留该改动

#### Scenario: 保留无效迭代

- **WHEN** 一次改动未改善指标或造成退化
- **THEN** 报告保留该次假设、改动与复跑结果

### Requirement: 结果适用范围

报告 SHALL 声明结论仅适用于当前合成数据集与版本，MUST NOT 外推为真实企业效果。

#### Scenario: 外推限制

- **WHEN** 报告给出指标结论
- **THEN** 明确标注数据为合成、样本规模与外推边界

### Requirement: 分组指标与未知值口径

评测 SHALL 按单据类型、困难模式与失败类型分组报告；缺失值与未知用量 MUST 单独标识，MUST NOT 当作零值参与计算。

#### Scenario: 按单据类型分组

- **WHEN** 对采购申请与费用报销样本计算指标
- **THEN** 报告分别给出两类单据的指标与样本数

#### Scenario: 按困难模式分组

- **WHEN** 评测包含重复发票、拆单、边界金额等困难样本
- **THEN** 报告按困难模式给出分组指标

#### Scenario: 未知用量不当零

- **WHEN** 模型调用缺少可用 Token 用量
- **THEN** 报告将成本或用量标记为未知，不按零值计算

### Requirement: 双模型同 Prompt 对比

评测 SHALL 使用同一留出集与同一 Prompt 版本比较两个模型，并绑定各自模型版本；报告 MUST 同时给出效果、P95 响应时长与成本差异。

#### Scenario: 同集同 Prompt 比较

- **WHEN** 对主模型与备用模型执行对比评测
- **THEN** 报告注明相同数据版本、样本数与 Prompt 版本

#### Scenario: 报告双模型差异

- **WHEN** 完成双模型对比
- **THEN** 报告分别列出两个模型的效果、P95、成本与退化项

### Requirement: 小样本不确定性与外推边界

评测报告 SHALL 说明样本规模、小样本不确定性及结论适用范围；样本量有限时 MUST 将结果表述为探索性结论，不得宣称统计显著或真实企业效果。

#### Scenario: 声明样本规模

- **WHEN** 生成一份评测报告
- **THEN** 报告列出样本总量、分组样本数与留出集规模

#### Scenario: 声明小样本不确定性

- **WHEN** 样本量不足以支持稳定结论
- **THEN** 报告说明不确定性，并将指标限定为探索性结果
