# Proposal

## Why

企业审批（采购申请、费用报销）依赖人工核对供应商、限额、预算与发票，成本高且口径不一；需要建设一个有真实企业价值、可复跑、可审计的 Agent 示例，而不是为设计而设计的演示。

项目先建立可独立运行的人工审批工作流（V0 基线），再把 Agent 作为可选增强节点插入（V1 增强）。Agent 默认先计划后执行，硬规则直接给出 `NOT_PASS`，不确定时进入有界 ReAct 复核，最终只输出 `PASS` / `NOT_PASS`；行动草稿（L2.5）必须由人工确认后才转为正式操作，确认发生在 Agent 循环结束后的工作流人工节点。最终审批权始终由人工持有。

以 Apache OFBiz（Apache-2.0）演示数据为表结构与真实感种子、本地合成审批单为评测数据，可以在不抓取网站、不接触真实企业数据的前提下，建立“V0 基线 + 可选 Agent 节点 + 两态建议 + 人工复核 + 审计回放 + 同集评测”的完整闭环。

## What Changes

- 新增 7 个能力规格：`approval-data`、`approval-decision`、`approval-workflow`、`controlled-agent`、`approval-audit`、`approval-evaluation`、`approval-workbench`。
- 仅支持采购申请与费用报销两种单据，对应两条本地审批工作流；不提供可视化流程设计器或任意流程编排能力，也不做动态加签、抄送、转办、委派或复杂会签规则。
- 工作流采用 V0 基线 / V1 增强：V0 为纯人工审批路径，必须独立可跑；V1 在 V0 上插入可选 Agent 增强节点。Agent 关闭、失败或超预算时回落到 V0，不阻塞人工审批。
- 建立完整的流程定义、版本、定义快照、节点、流转、审批人规则、实例、任务与操作记录模型；核心表结构参考 Apache OFBiz 工作流实体，但在本项目独立建表，不依赖完整 ERP 或其运行时。
- 审批单采用单据头 + 单据体结构，参考 OFBiz `OrderHeader`/`OrderItem` 与 `Invoice`/`InvoiceItem` 模式；采购与费用共用明细表，通过类型和扩展字段区分；打回后新增单据头修订记录，历史头体不覆盖。
- 人员、部门、角色与功能权限复用脚手架既有用户组织与 RBAC；工作流仅保存审批人规则引用和任务处理人快照，不重复建设人员、部门或权限模型。
- 预审建议采用两态契约：`PASS`（建议通过）与 `NOT_PASS`（不建议通过）。`NOT_PASS` 包含硬规则命中、证据不足与不确定未解决，用原因码和风险等级区分，不表示最终拒绝。
- Agent 默认执行有界证据计划（Plan-and-Execute）；硬规则命中直接 `NOT_PASS`；多义、冲突、证据不足或工具失败时进入有界 ReAct 复核；ReAct 后仍未解决输出 `NOT_PASS + UNRESOLVED_UNCERTAINTY`。
- Agent 目标自主性为 L2.5：只读调查、两态建议与行动草稿（审批意见、建议条件、建议路由、待办备注）；草稿不写业务状态，循环结束后随节点结果进入人工节点，人工确认后才转为正式任务操作。
- 工具级 RAG：制度文本切块、Embedding、向量召回与引用溯源；原生 Function Calling 与 JSON 动作协议双模式共用同一工具契约。
- 引入 OFBiz 快照导入与合成审批单生成器，产出带版本清单、显式合成标记、调试/留出分离的数据集与独立真值（oracle + 人工抽检锚点）。
- Trace 记录与静态回放：零外部调用复现判定；Web 工作台展示提交、作业状态、流程时间线、人工待办、两态建议、Plan/ReAct 状态、行动草稿、原因码、证据与审计记录。
- 评测：误放行率、PASS 率、NOT_PASS 率、人工复核工作量、不确定未解决率、判定准确率、P95 与单均成本，支持阈值扫描、同集同口径对照、失败注入、badcase 回归与版本化报告。
- 结构命名调整：`approval_pre_review` 改为 `approval_agent_node_round`，增加 `node_instance_id` 与 `profile_code`；`current_pre_review_id` 改为 `current_node_instance_id` 并指向节点实例；`approval_agent_run` 增加 `draft_actions`，`approval_action_record` 增加 `draft_ref`。
- 本变更不涉及脚手架核心改动，不包含 Docker/CI/部署变更（后续独立变更）。

无破坏性变更（首个变更，无既有主规格）。

## Capabilities

### New Capabilities

- `approval-data`: 数据来源与许可记录、OFBiz 快照导入、合成审批单生成、独立真值与人工锚点、调试/留出集分离、版本清单与合成标记。
- `approval-decision`: 输入校验、供应商归一化与候选匹配、限额/预算/重复发票/拆单规则、两态预审建议与原因码契约、判定结果持久化。
- `approval-workflow`: V0 基线与 V1 可选 Agent 节点、流程版本与定义快照锁定、两态路由、审批人解析、人工任务、行动草稿确认、状态机、人工最终审批与完整流程审计。
- `controlled-agent`: 可选 Agent 节点、Plan-and-Execute、Bounded ReAct 不确定复核、工具白名单与只读隔离、工具级 RAG、Function Calling 双模式、预算/终止/降级、L2.5 行动草稿。
- `approval-audit`: Trace 关联与关键步骤、判定与流程依据追溯、Plan/ReAct 与草稿确认记录、静态回放、信息最小化。
- `approval-evaluation`: 两态指标口径、阈值扫描与错配成本、同集同口径对照、策略对照、失败注入、版本化报告、badcase 归因与回归。
- `approval-workbench`: 复用脚手架认证与响应信封、单条提交与作业状态、流程时间线、人工待办与处理、两态建议与证据展示、行动草稿确认、页面五态、Web 不承载判定逻辑。

### Modified Capabilities

（无；本项目尚无已同步主规格，本变更不修改既有能力。）

## Impact

- 后端：`backend/app/plugin/` 新增业务模块（数据、判定、工作流、Agent、审计、评测），新增 Alembic 迁移；复用脚手架认证、用户、部门、角色与 RBAC，不改 `app/core/`、认证/RBAC 与 `app/modules/ai`。
- 前端：`frontend/web` 新增审批工作台页面与路由，覆盖提交、列表、详情、流程时间线、人工任务处理与行动草稿确认；复用现有认证、请求封装与响应信封。
- 数据：新增流程定义、版本、定义快照、节点、流转、审批人规则、单据根记录、单据头修订、单据体、实例、任务、操作记录、判定/Agent/Trace 表、Agent 逐调用成本账本，以及供应商、历史发票、部门预算、制度文本 4 张本地参考表；`approval_pre_review` 重命名为 `approval_agent_node_round`，表数量仍为 22；不新增第二套人员、部门、角色或权限表。
- 工作流来源：参考 Apache OFBiz 的 `WorkflowPackage`、`WorkflowProcess`、`WorkflowActivity`、`WorkflowTransition`、`WorkflowParticipant`、`WorkEffort`、`WorkEffortPartyAssignment`、`WorkEffortStatus` 等核心实体，按审批场景裁剪为本地模型，不直接连接或写入 OFBiz 数据库。
- 依赖：可能需要 LLM SDK、Embedding 与检索依赖；新增依赖属于 L2，实施前单独确认并记录。
- 测试：后端 pytest、前端测试、工作流状态机测试、Plan/ReAct 策略对照、L2.5 草稿确认测试、评测脚本与版本化报告。
- 文档：行为契约只进入 `openspec/` delta specs；`docs/external/` 仅作工程参考，不参与验收。

## 需求来源与授权

- 来源：用户明确选择“企业审批审核 Agent（采购申请、费用报销）”方向，确认“OFBiz 表结构 + 真实感种子 + 本地合成审批单”的数据路线，确认“不抓取网站、不绕过任何防护”；进一步确认仅两条本地工作流、完整审批表结构、人工最终审批。
- 本次确认：Agent 作为工作流可选增强节点，而不是前置阶段或固定第一节点；最终输出只有 `PASS` / `NOT_PASS` 两态；默认 Plan-and-Execute，不确定进入 Bounded ReAct，硬规则直接 `NOT_PASS`；项目开发完成目标为 L2.5 行动草稿；引入工具级 RAG 与 Function Calling 双模式。
- 级别：L2（数据模型、接口、规则内核、评测口径、依赖）。本变更当前只完成规划产物；实施须经 Review 与当次明确批准，编写者不能自行批准自己的 L2 改动。
- 允许：`backend/app/plugin/` 业务模块、`frontend/web` 页面、`openspec/` 规划产物、独立测试与评测脚本、必要的 Alembic 新迁移。
- 禁止：修改 `app/core/`、认证/RBAC、脚手架已有迁移历史、`docker/` 与部署配置、CI；抓取网站或绕过防护；使用真实企业数据、真实密钥或客户数据；引入未核实许可证的外部代码；直接依赖完整 ERP。

## 事实、假设与未决问题

- 已确认事实：OFBiz 为 Apache-2.0，演示数据覆盖 Party/Order/Invoice/Payment/Budget 等表结构，工作流组件提供 Package/Process/Activity/Transition/Participant 与 WorkEffort 系列实体；脚手架为 FastapiAdmin（FastAPI + Vue3）；本工程尚无既有主规格与业务实现。
- 非阻塞假设：合成规模 500–2000 条，困难样本不低于 15%，人工抽检锚点 10–20%；人工抽检由项目所有者完成；演示运行于单机环境。
- 未决问题（实施前确认，不影响规格方向）：LLM 提供方与模型配置；两条流程的具体审批角色、金额分支与阈值；Embedding 模型与向量索引实现；证据门槛与各阈值的具体数值。这些影响 design/tasks 的配置与命令，实施前需明确。
