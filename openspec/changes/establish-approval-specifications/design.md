# Design

## Context

见 `proposal.md` 的动机与范围。当前工程是 FastapiAdmin 脚手架：`backend/app/plugin/` 与业务前端为空，无既有主规格与业务表；脚手架提供 FastAPI、SQLAlchemy、Alembic、RBAC、统一响应信封与 Vue3/Element Plus 前端。约束是：不修改 `app/core/`、认证与 `app/modules/ai`，不抓取网站，数据只用 OFBiz 演示快照与本地合成审批单。行为要求见本变更的七份 delta specs，本文只记录实现取向与取舍。

## Goals / Non-Goals

**Goals:**

- 建立采购申请、费用报销两条本地审批工作流，流程定义、运行实例、人工任务与审计记录完整落库。
- 先交付可独立运行的 V0 基线工作流，再以可选 Agent 节点组成 V1 增强流程。
- Agent 默认 Plan-and-Execute，硬规则直接 `NOT_PASS`，不确定进入 Bounded ReAct，最终只输出 `PASS` / `NOT_PASS`。
- Agent 目标自主性为 L2.5：只读调查、两态建议与行动草稿；循环结束后人工确认才转为正式操作。
- 数据、规则、Prompt、模型、流程版本与定义快照随结果持久化，支持静态回放与同集评测。
- 复用脚手架认证、响应信封与迁移机制，业务代码集中在 plugin 与前端页面。

**Non-Goals:**

- 不做可视化流程设计器、任意流程编排、通用 BPMN 引擎、多租户、动态加签、抄送、转办、委派或复杂会签规则。
- 不做组织架构建模、真实 ERP 对接、付款执行或消息通知平台。
- 不做流式对话、长期记忆、多 Agent 协作、MCP 或自由 ReAct。
- 不在本变更内引入 Docker、CI、部署、鉴权模型改动或检索基础设施。
- 不追求真实企业数据上的泛化结论，评测只对合成数据集负责。

## 分阶段实施

| 阶段 | 范围 | 出口标准 |
|---|---|---|
| M0 Schema 冻结（仅文档） | 逐表评审 22 张表的主键、业务唯一键、状态枚举、快照字段、外键与删除策略、跨库类型；确认 `approval_agent_node_round` 命名与 `approval_instance.request_id` 唯一键语义；产出 M1 迁移输入清单 | 无未决结构问题；结论写入 D10 与 Open Questions；本阶段不写迁移与业务代码 |
| M1 V0 可运行 | 首次迁移建 20 张核心表；参考数据、判定内核、两条 V0 流程、审批人解析、人工任务与状态机、API 与工作台 | 两条流程可提交、预审、人工同意/拒绝/打回、重新提交；迁移可 downgrade；核心测试通过 |
| M2 Agent 增强 | 补 2 张 Agent 账本表；Provider 抽象、默认关闭、Plan/Bounded ReAct、只读工具、预算、降级、行动草稿、Trace | Agent 关闭走 V0；开启只提供建议与草稿，不直接终态；预算/超时/非法输出可降级 |
| M3 证据 | 合成数据与真值、留出集、指标报告、同集对照、badcase 回归、静态回放、演示脚本 | 有一份可复跑报告与 3–5 分钟演示；报告声明合成数据边界 |

## Decisions

### D1 分层：数据与判定 + 工作流 + 可选 Agent 节点 + 审计评测

业务模块按依赖方向分层：`approval_data`（数据与真值）、`approval_decision`（规则内核）、`approval_workflow`（流程定义与状态机）、`approval_agent`（可选 Agent 节点）、`approval_audit`（Trace/回放）、`approval_eval`（离线评测）、`approval_api`（工作台接口）。判定内核不依赖模型与网络；工作流依赖判定建议但不由 Agent 直接驱动终态；审计与评测只读已存产物。

替代方案：把 Agent 作为主判定器（否决：不可复现、审计弱）；采用通用工作流框架（否决：两条固定流程不需要完整 BPMN 运行时）；把流程逻辑写死在接口中（否决：无法版本锁定、无法还原任务来源）。

### D2 数据：OFBiz 仅作表结构与种子参考

OFBiz 演示数据导入为本地快照（JSON/CSV + 清单），进入供应商、历史发票、部门预算与制度文本等本地参考表；合成生成器读取快照事实，按版本化参数注入困难模式，只写业务事实，不写标签。真值由独立脚本按另一套实现生成，并与判定实现隔离；人工抽检通过独立清单覆盖 10% 以上样本。

替代方案：直接以 OFBiz 表结构建库（否决：表多且与审批场景耦合弱，迁移面大）；随机纯合成（否决：缺少真实感分布）。

### D3 规则内核：有序规则 + 两态预审建议

规则按固定顺序执行：输入校验 → 供应商归一化与匹配 → 重复发票 → 限额 → 预算 → 拆单。每条规则输出 `pass`、`hard_fail`、`uncertain` 及原因码；聚合规则为：

- 任一硬规则失败 → `NOT_PASS`，原因码保留具体规则；
- 存在不确定项 → `NOT_PASS`，原因码保留 `UNCERTAIN_*`，交由 Agent 或人工复核；
- 全部通过且满足证据门槛 → `PASS`。

两态结果只作为工作流路由输入，不直接产生流程终态。规则参数集中为版本化配置，结果记录 `rule_version`、`rule_snapshot`、`data_snapshot` 与 `code_version`，保证静态回放不依赖当前配置。

替代方案：规则打分加权（否决：难以解释单条原因码）；LLM 直接给两态（否决：不可复现）。

### D4 Agent：工作流内可选增强节点，默认关闭

Agent 不是前置阶段，也不是流程第一个节点。V1 在提交之后、人工审核之前插入可选 `AGENT` 节点；Agent 关闭、失败或超预算时，工作流按 V0 基线继续。Agent 控制循环在一次作业内无人值守完成，运行期间不等待、请求或接受人工输入；人工确认与最终审批只在循环结束、节点结果返回并由工作流路由到人工节点后发生。

Agent 默认执行 **Plan-and-Execute**：

1. Planner 生成有界证据计划（最多 6 项：供应商、限额、预算、重复发票、拆单、制度依据）；
2. Executor 逐项调用只读工具，每项输出 `PASS` / `FAIL` / `UNKNOWN` / `SKIPPED` / `ERROR`；
3. 硬规则命中直接 `NOT_PASS`，不进入 ReAct；
4. 多义、冲突、证据不足或工具失败时进入 **Bounded ReAct** 复核（最多 2–3 步、1 次补计划）；
5. ReAct 后仍未解决输出 `NOT_PASS + UNRESOLVED_UNCERTAINTY`；
6. 最终只输出 `PASS` / `NOT_PASS`。

工具为只读适配器（供应商查询、历史发票、预算余额、制度检索）。制度检索采用工具级 RAG：切块、Embedding、向量召回、引用溯源；无召回时返回“无依据”，不得编造。模型访问支持原生 Function Calling 与 JSON 动作协议双模式，两种模式共用工具契约、权限、预算、Trace 与降级。L2.5 行动草稿（审批意见、建议条件、建议路由、待办备注）只读展示，人工确认后才转为正式操作。

预算含步数、时长、Token 与成本，全部写入运行记录；每次模型或工具调用追加到 `approval_agent_call`，未知用量保留预算预留，崩溃前已发生调用仍可记账。模型接入抽象为 Provider 契约，未配置时按 `MODEL_NOT_CONFIGURED` 降级到基线建议；`APPROVAL_AGENT_ENABLED` 默认关闭，保证演示稳定。

替代方案：把 Agent 挂在通用聊天会话底座（否决：边界不符且聊天模块冻结）；自由 ReAct（否决：预算与循环不可控）；Agent 作为流程前置阶段（否决：关闭即阻塞流程）。

### D5 工作流：V0 基线 + V1 可选 Agent 节点

V0 与 V1 是同一条流程的两个版本，不是四条流程：

```text
V0 基线（Agent 关闭）:
  提交 → 部门/直属负责人审批 → 财务审批 → 结束

V1 增强（Agent 可选）:
  提交 → [Agent 增强节点]
    ├─ PASS → 部门/直属负责人审批 → 财务审批 → 结束
    └─ NOT_PASS → 人工复核 → 部门/直属负责人审批 → 财务审批 → 结束
```

Agent 节点只返回结构化结果，不拥有流转权。`PASS` 进入正常人工审核，`NOT_PASS` 进入人工复核；人工复核同意后进入正常审批，拒绝则终态，打回则补充材料。金额等条件通过版本化流转配置表达。

初始审批人规则使用指定用户、角色或部门，不建设组织架构建模，也不依赖完整 ERP 解析直属上级。角色或部门规则在节点激活时展开为多个具体用户，每个用户生成一条独立任务；任务只指向用户，不指向部门或角色。当前不做会签，节点完成模式固定为 `ANY`：任意一名审批人完成有效操作后，节点只推进一次，其余未处理任务关闭并记录原因。无法解析审批人时阻断节点并记录原因，不自动跳过。

组织与权限边界：人员、部门、角色、菜单与功能权限复用脚手架既有模型和 RBAC。`approval_assignee_rule` 只保存规则来源类型与脚手架对象 ID，不复制组织数据；`approval_task.assignee_user_id` MUST 指向具体 `sys_user.id`，并保存任务生成时的处理人 ID、姓名、部门与角色展示快照，保证人员后续变更不破坏历史审计。运行时先校验脚手架功能权限，再校验任务归属、节点状态与操作权限。不新增第二套 `sys_user`、`sys_dept`、`sys_role` 或权限表，也不采用 OFBiz Party 人员模型。

流程实例发起时锁定流程版本与定义快照（`flow_version_id`、`flow_code`、`flow_version_no`、`flow_definition_snapshot`）。系统不提供流程变更、发布或版本切换接口；版本表与实例快照用于完整建模、审计与未来扩展。Agent 节点由异步作业执行，人工任务跨等待周期持久化；人工操作通过事务校验任务归属与当前状态后推进流程。打回创建新审核轮次与 `approval_request_revision` 单据头修订记录；进入 V1 Agent 节点时再创建 `approval_agent_node_round` 轮次记录；旧头体、节点、任务与判定均保留，运行记录通过 `request_revision_id` 指向对应修订。

工作流执行保持轻量：节点处理器通过内部契约返回“下一节点或终态”，工作流服务负责调用下一节点、创建节点实例/人工任务、写入操作与 Trace；节点之间不通过 HTTP 串联。终态统一由工作流服务收尾，关闭未完成任务并保证重复请求幂等。结束节点只做流程收尾，不产生新的审批结论。

替代方案：把两条流程写死在代码中（否决：不利于版本与定义快照锁定、测试与审计）；做可视化流程设计器（否决：当前无真实需求且显著扩大范围）。

### D6 存储：参考 OFBiz 核心实体的独立审批表

工作流模型参考 Apache OFBiz `release11.04` 的 `WorkflowPackage`、`WorkflowProcess`、`WorkflowActivity`、`WorkflowTransition`、`WorkflowParticipant`、`WorkflowParticipantList`、`WorkEffort`、`WorkEffortAssoc`、`WorkEffortPartyAssignment`、`WorkEffortStatus` 等实体，并参考 `OrderHeader`/`OrderItem`、`Invoice`/`InvoiceItem`、`Budget`/`BudgetItem` 的头体与参考数据模式。本地表按审批场景裁剪，不直接连接或写入 OFBiz 数据库。实施前须登记参考快照、来源路径与校验和。

| 本地表 | OFBiz 参考 | 职责 |
|---|---|---|
| `approval_flow` | `WorkflowSpecification` / `WorkflowPackage` | 流程稳定身份与编码 |
| `approval_flow_version` | `WorkflowPackage.packageVersion` / `WorkflowProcess.processVersion` | 合并后的业务流程版本、发布状态与定义快照 |
| `approval_node_definition` | `WorkflowActivity` | 节点类型、名称、顺序与执行配置 |
| `approval_transition_definition` | `WorkflowTransition` | 来源、目标、条件、优先级与扩展配置 |
| `approval_assignee_rule` | `WorkflowParticipant` / `WorkflowParticipantList` | 审批人来源、顺序与兜底规则 |
| `approval_request` | `OrderHeader` / `Invoice` | 单据根身份、类型、当前状态与当前修订指针 |
| `approval_request_revision` | `OrderHeaderChange` / `Invoice` | 单据头修订历史、提交时部门快照与业务字段 |
| `approval_request_line` | `OrderItem` / `InvoiceItem` | 采购/报销单据体明细，按修订版本保留 |
| `approval_job` | 作业扩展 | Agent 节点作业、节点实例关联、状态与幂等 |
| `approval_agent_node_round` | 轮次扩展 | Agent 节点轮次进度、profile、状态、起止时间与作业一对一关联 |
| `approval_instance` | `WorkEffort` | 审批实例、当前状态、锁定流程版本、定义快照与变量 |
| `approval_node_instance` | `WorkEffort` / `WorkEffortAssoc` | 实际节点执行记录与轮次 |
| `approval_task` | `WorkEffortPartyAssignment` | 人工任务、具体处理人用户 ID、状态、快照、关闭原因与节点关联 |
| `approval_action_record` | `WorkEffortStatus` | 同意、拒绝、打回、撤回、草稿确认等追加式历史 |
| `approval_decision` | 判定扩展 | 两态预审建议、规则命中、输入/规则/数据快照与版本 |
| `approval_agent_run` | Agent 扩展 | Plan/ReAct 动作、观察、用量、建议、行动草稿、终止原因与运行配置快照 |
| `approval_agent_call` | Agent 扩展 | 逐模型/工具调用、Token、价格、成本与预算预留账本 |
| `approval_trace_event` | 审计扩展 | 判定与流程事件，关联实例、节点、任务与单据修订，按 Trace + 序号追加 |
| `approval_ref_vendor` | `Party` | 供应商候选与归一化名称 |
| `approval_ref_invoice` | `Invoice` / `InvoiceItem` | 历史发票与重复检测参考 |
| `approval_ref_budget` | `Budget` / `BudgetItem` | 按脚手架部门对齐的预算参考 |
| `approval_ref_policy` | 本地扩展 | 公开制度文本、版本与生效区间 |

关键约束：`approval_flow.code` 唯一，`approval_flow_version(flow_id, version_no)` 唯一；`approval_request_revision(request_id, revision_no)` 唯一，`approval_request_line(request_revision_id, line_no)` 唯一；`approval_job.idempotency_key` 唯一；`approval_agent_node_round(node_instance_id, round_no, attempt_no)` 与 `job_id` 唯一，Agent 节点状态与作业、实例状态分层；`approval_instance` 锁定 `flow_version_id`、`flow_code`、`flow_version_no` 与 `flow_definition_snapshot`，`current_node_instance_id` 指向当前节点实例；`approval_task.assignee_user_id` MUST 指向具体用户，`(node_instance_id, assignee_user_id)` 唯一，同一节点按规则展开为多条人员任务，任意一条有效操作后关闭其余任务并记录 `close_reason`；`approval_agent_call(agent_run_id, seq)` 唯一，未知用量保留预算预留；`approval_action_record`、`approval_trace_event` 与 `approval_agent_call` 只追加不覆盖；快照类字段用 JSON 列保存。`approval_agent_run.draft_actions` 只保存行动草稿，人工确认后才由 `approval_action_record.draft_ref` 引用并执行正式操作。审批人规则通过外键或逻辑约束引用脚手架既有用户、角色、部门标识，工作流迁移 MUST NOT 新建重复人员表。

替代方案：复用脚手架既有业务表（否决：语义不符且会污染脚手架模块）；文件存储 Trace（否决：查询与回放一致性差）；直接复用 OFBiz 工作流表（否决：引入完整 ERP 耦合与不必要的实体）。

### D7 异步作业：进程内后台执行 + 状态轮询

提交后创建 `approval_job` 并在 API 进程内后台执行规则基线；仅当流程进入 V1 Agent 节点时创建 `approval_agent_node_round` 并执行 Agent 预审；前端轮询作业状态；进程重启时未完成作业标记 `failed` 并保留原因。工作流实例与人工任务独立持久化，不因作业完成而自动结束。

替代方案：Celery/消息队列（否决：新增基础设施与部署面）；同步判定（否决：无法展示 queued/running 状态与超时语义）。

### D8 Web：提交、待办、详情与时间线

前端新增审批列表、提交、详情与待办页面，复用现有请求封装、认证与权限指令；单据页采用“一个页面 + 单据头 + 单据体”的结构，采购与费用通过动态表单切换。草稿仅申请人可编辑，已提交单据只读，打回后按新修订版本补充并重新提交；审批人默认只读单据并通过任务执行同意、拒绝或打回。详情页分区展示两态建议、Plan/ReAct 状态、计划项状态、原因码、规则命中、供应商候选、版本、Trace、流程时间线与人工操作记录。行动草稿在人工任务页展示，支持接受、编辑或拒绝；只有人工确认后才调用正式任务操作。页面不实现任何判定、审批人解析或流程跳转规则，所有状态来自后端接口。

### D9 审计与评测：同源产物

Trace 事件在判定与流程推进过程中追加写入，记录 Plan、ReAct 复核、草稿确认、流程与人工操作；回放只读取已存输入、规则/数据快照与事件，不回源外部依赖；Agent 逐调用成本从 `approval_agent_call` 汇总，未知用量单独标识；评测脚本直接消费判定与真值表，输出 Markdown + JSON 报告并按版本命名。阈值扫描与失败注入在同一脚本框架内以参数切换。`PASS` 指标统一表述为预审建议通过率，不冒充最终审批通过率。

### D10 Schema 冻结与增量演进

逻辑模型以 22 张 `approval_*` 表为 v1。M0 只做文档评审，不写迁移；M1 首次迁移建 20 张核心表，`approval_agent_run`、`approval_agent_call` 在 M2 补齐。

- 冻结项：主键、业务唯一键、状态枚举语义、版本与快照字段、只追加表语义、金额 `DECIMAL(18,2)` + `currency_code`、时间统一 UTC、外键删除策略。
- 可演进项：新增可空列、索引、JSON 扩展字段、向后兼容的枚举值、独立新表。
- 禁止项：修改主键或唯一键、修改状态语义、拆分快照字段、使用数据库 ENUM/触发器/存储过程、为未来预建空表。
- 迁移验收：SQLite、MySQL、PostgreSQL 均执行 upgrade 与 downgrade；唯一约束、并发与幂等路径有测试覆盖。

## Risks / Trade-offs

- [合成数据与判定实现同源导致过拟合] → 生成器只产事实、真值走独立实现、保留留出集与人工锚点，报告声明外推边界。
- [规则阈值在演示集上过拟合] → 阈值扫描报告同时给出误放行率与 PASS 率，保留无效迭代记录。
- [Agent 输出不稳定影响演示] → 默认关闭 Agent，未配置模型即降级；所有失败路径有原因码。
- [Bounded ReAct 路径发散或成本放大] → 仅在不确定项触发；最多 2–3 步、1 次补计划；复用预算、工具白名单与循环检测。
- [行动草稿被误认为已执行] → 草稿只读展示，人工确认后才写操作记录；未确认不改变业务状态。
- [流程定义错误导致任务无法分派] → 发布前校验节点、流转与审批人规则；无法解析时阻断并记录，不自动跳过。
- [人工操作并发或重复提交造成状态倒退] → 任务状态条件更新、操作幂等与追加式历史。
- [进程内异步作业在重启时丢失] → 作业状态持久化并标记失败，可重新提交（幂等键区分）。
- [新增依赖扩大攻击与维护面] → 依赖单独批准，模型密钥只走环境变量，工具适配器只读。
- [OFBiz 工作流实体较多，直接照搬会过度建模] → 仅参考核心定义与 WorkEffort 系列思路，保留流程、节点、任务、状态历史四类核心模型。

## 影响面与兼容性

- 新增 Alembic 迁移只建新表与索引，不改动脚手架既有表；升级/降级只影响业务表。
- `approval_pre_review` 重命名为 `approval_agent_node_round`，表数量仍为 22；首次迁移（M1）建 20 张核心表，M2 补 `approval_agent_run`、`approval_agent_call` 两张 Agent 账本表；`current_node_instance_id` 指向节点实例，Agent 轮次通过 `node_instance_id` 查询。
- 新增接口挂在脚手架现有 v1 路由与响应信封下，不修改既有接口签名。
- 前端只新增路由与页面，不改现有菜单与布局组件；新增审批功能权限标识并注册到脚手架 RBAC，不另建权限模型。
- 未启用 Agent 或无模型配置时，系统使用 V0 基线建议进入人工节点，属于预期兼容路径。

## 迁移与回滚

- 部署（M1）：执行首次迁移（20 张核心表）→ 导入 OFBiz 快照并生成合成数据集 → 生成真值与划分 → 发布 V0/V1 流程定义 → 启用工作台路由；Agent 保持默认关闭。
- 部署（M2）：补建 `approval_agent_run`、`approval_agent_call` 两张账本表 → 启用 Agent 节点配置。
- 回滚：关闭工作台入口与 Agent 开关即可停止业务使用；`alembic downgrade` 删除新增业务表（演示数据可重建）；脚手架核心不受影响。
- 版本回退：数据集、规则、Prompt、流程定义均按版本固定，历史报告与实例可用对应版本复跑，不覆盖既有版本。

## Open Questions

- LLM 提供方与默认模型型号：影响环境变量与联调方式，不改变 Provider 契约与规格。
- 两条流程的具体审批角色、金额分支与阈值：影响初始种子配置，不改变工作流表结构与状态机。
- Embedding 模型与向量索引实现：工具接口已固定，可后续替换实现。
- 证据门槛与各阈值的具体数值：由评测扫描后确定并记录，不影响本设计与任务拆分。
- `approval_agent_node_round` 的命名与 V0 确定性预审的归属：M0 确认是否改为 `approval_node_round`，会影响表名与规格引用。
- `approval_instance.request_id` 唯一约束：M0 确认撤回后重新提交/新建实例的语义，决定是否放开唯一键。
