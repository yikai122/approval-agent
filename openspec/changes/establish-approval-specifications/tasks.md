# Tasks

> 工作目录：后端命令在 `backend/` 执行，前端命令在 `frontend/web/` 执行，OpenSpec 命令在仓库根执行。未实际执行的命令不得勾选，未覆盖项须在交付说明中列出。
>
> 执行顺序：M0 Schema 冻结（仅文档）→ 1.2 模块骨架 → 1.4–1.8 数据与真值 → 2.x 判定内核 → 3.1/3.2 首次迁移（M1 首项）→ 3.3–3.11 工作流 → 7.x 工作台 → 4.x Agent → 5.x Trace/回放 → 6.x 评测 → 8.x 集成验收。编号保持稳定，实际执行按依赖顺序推进，不按编号机械执行。

## 0. M0 Schema 冻结（仅文档）

- [ ] 0.1 以 `docs/external/dbdd.md` 为输入，逐表核对 22 张 `approval_*` 表的主键、业务唯一键、状态枚举、快照字段、外键与删除策略、跨库类型兼容，结论写入 `design.md`；验证：22 张表逐项有结论，未决项显式列出
- [ ] 0.2 确认 `approval_agent_node_round` 与 V0 确定性预审的归属，记录“保持/改名”结论并同步受影响的规格与设计引用；验证：相关文档引用一致，无同名歧义
- [ ] 0.3 确认 `approval_instance.request_id` 唯一约束与撤回后重新提交/新建实例的语义，记录结论；验证：结论写入 `design.md`，相关规格无矛盾
- [ ] 0.4 产出 M1 首次迁移输入清单（表清单、分批范围、关键约束、类型与待确认项），作为 3.1/3.2 的输入；验证：清单覆盖 22 张表，M1 可直接按清单建表

## 1. 范围确认与数据底座

- [ ] 1.1 确认本变更的 L2 实施授权与未决项（LLM 提供方、Embedding/向量索引、两条流程的审批角色/金额分支/阈值、依赖引入方式），确认两态输出、Plan/Bounded ReAct、L2.5 行动草稿与 V0/V1 范围，把批准结论与日期记录到本文件验收记录；无当次明确批准不得进入实施
- [ ] 1.2 在 `backend/app/plugin/module_approval/` 建立模块骨架与原因码常量，验证：`cd backend && uv run python -c "from app.plugin.module_approval import reason_codes"` 成功，`uv run ruff check app/plugin/module_approval` 通过
- [ ] 1.3 登记 OFBiz 工作流实体参考来源、版本/快照、许可证与校验和，并记录本地表与 `WorkflowPackage`、`WorkflowProcess`、`WorkflowActivity`、`WorkflowTransition`、`WorkflowParticipant`、`WorkEffort` 系列的映射关系，验证：参考清单字段齐全且本地模型不依赖 OFBiz 运行时
- [ ] 1.4 实现 OFBiz 业务快照导入脚本与数据清单（来源、许可证、快照标识、校验和），验证：固定快照复跑两次得到相同校验和，`cd backend && uv run pytest tests/approval/test_import.py -q` 通过
- [ ] 1.5 实现合成生成器（只产出业务事实、固定种子可复跑、困难模式参数化），验证：`uv run pytest tests/approval/test_generator.py -q` 通过，且生成结果不含结论/原因码字段、固定种子两次输出哈希一致
- [ ] 1.6 实现独立真值脚本、人工抽检清单与调试/留出集划分，真值使用 `PASS` / `NOT_PASS` 两态结论与风险类型；验证：`uv run pytest tests/approval/test_truth_split.py -q` 通过，抽检覆盖率不低于 10%，留出集未被调试脚本引用
- [ ] 1.7 生成数据质量报告与版本清单（生成器版本、种子、真值版本、划分、校验和），验证：清单字段齐全、报告可由同一清单复跑生成；在 `backend/app/plugin/module_approval/README.md` 记录导入与再生成命令并逐条执行通过
- [ ] 1.8 独立审查数据与真值隔离设计（生成器与真值是否真正解耦、留出集是否泄漏），严重问题关闭后记录审查结论

## 2. 判定内核与持久化

- [ ] 2.1 实现输入校验规则（必填字段、金额、币种），验证：`uv run pytest tests/approval/test_decision_input.py -q` 覆盖缺失字段与非法取值路径，非法输入输出 `NOT_PASS + INPUT_INVALID`
- [ ] 2.2 实现供应商归一化与候选匹配（唯一命中、多义、未找到），验证：`uv run pytest tests/approval/test_decision_vendor.py -q` 通过，多义或未找到输出 `NOT_PASS`
- [ ] 2.3 实现限额、预算、重复发票与拆单检测，验证：`uv run pytest tests/approval/test_decision_rules.py -q` 覆盖超限、等于限额、余额边界、重复与拆单模式
- [ ] 2.4 实现两态预审建议聚合与原因码输出，硬规则命中直接 `NOT_PASS`，验证：`uv run pytest tests/approval/test_decision_aggregate.py -q` 覆盖 `PASS` / `NOT_PASS`、硬规则优先级、相同输入结果可复现且结果不直接改变流程终态
- [ ] 2.5 实现判定结果持久化与按审批单检索，验证：集成测试断言版本、规则命中、候选、两态建议、原因码、输入/规则/数据快照与 Trace 标识可查；`uv run pytest tests/approval/test_decision_persist.py -q` 通过
- [ ] 2.6 在模块 README 记录规则顺序、原因码表、两态建议与流程终态的区别，验证：文档中命令逐条可执行通过

## 3. 工作流表结构与 V0/V1 流程

- [ ] 3.1 （M1 首项）新增流程定义与版本表（`approval_flow`、`approval_flow_version`）、节点定义表、流转定义表与审批人规则表，生成并应用迁移，验证：`uv run main.py upgrade --env=dev` 成功，流程编码与版本唯一约束测试通过
- [ ] 3.2 （M1 首项）新增单据根记录、单据头修订与单据体表（`approval_request`、`approval_request_revision`、`approval_request_line`）、运行表（`approval_job`、`approval_agent_node_round`、`approval_instance`、`approval_node_instance`、`approval_task`、`approval_action_record`）、判定/Trace 表（`approval_decision`、`approval_trace_event`，`approval_action_record.draft_ref`）及 4 张 `approval_ref_*` 参考数据表，M1 合计 20 张；`approval_agent_run`（含 `draft_actions`）与 `approval_agent_call` 两张 Agent 账本表在 M2 由 4.6 补建，验证：迁移升级/降级测试通过，实例锁定流程版本与定义快照，`approval_agent_node_round.node_instance_id` 关联 Agent 节点实例且 `profile_code` 可区分预审 profile，`approval_instance.current_node_instance_id` 指向当前节点实例，运行记录统一引用 `request_revision_id`，任务与操作记录外键完整，单据头/体按修订版本保留历史
- [ ] 3.3 实现流程发布前校验（节点可达、流转完整、审批人规则有效、仅允许采购与费用报销），验证：`uv run pytest tests/approval/test_workflow_definition.py -q` 覆盖无效流程被拒绝
- [ ] 3.4 发布采购申请与费用报销两条流程的 V0 基线与 V1 增强版本：V0 为提交、负责人审批、财务审批、结束；V1 在提交后插入可选 Agent 节点，配置 `PASS` 到正常审核、`NOT_PASS` 到人工复核、失败到基线的路由，验证：两条流程的 V0/V1 可查询且版本已发布
- [ ] 3.5 实现流程版本与定义快照锁定及实例发起，实例创建时先创建当前节点实例并回填 `current_node_instance_id`；若进入 Agent 节点，再创建 `approval_agent_node_round=QUEUED` 并设置 `profile_code=PRE_REVIEW`，验证：`uv run pytest tests/approval/test_workflow_instance.py -q` 覆盖实例记录流程版本、定义快照、当前节点实例与 Agent 轮次，且系统不提供流程变更、发布或版本切换接口
- [ ] 3.6 实现轻量节点状态机与内部节点处理接口，节点通过后调用下一节点，非法流转拒绝推进；验证：`uv run pytest tests/approval/test_workflow_transition.py -q` 覆盖 `PASS` 正常审核、`NOT_PASS` 人工复核、Agent 失败回落 V0、内部节点调用与非法跳转
- [ ] 3.7 实现审批人规则解析（指定用户、角色、部门与兜底），规则只引用脚手架既有用户/角色/部门 ID；角色或部门展开为多个具体用户，每个用户生成一条独立任务，`assignee_user_id` 只指向用户并保存处理人展示快照；验证：`uv run pytest tests/approval/test_workflow_assignee.py -q` 覆盖正常解析、部门/角色多人展开、无有效审批人阻断、不自动跳过、脚手架组织数据不被复制
- [ ] 3.8 实现人工任务生成、同意、拒绝、打回与撤回，同一节点多人任务采用 `ANY` 完成模式，任意一人有效操作后关闭其余任务并记录原因，节点只推进一次；统一处理已通过、已拒绝、已撤回终态并关闭未完成任务；验证：`uv run pytest tests/approval/test_workflow_task.py -q` 覆盖权限、任务归属、同节点任务关闭、并发只有一人生效、终态收尾、终态不可操作与重复操作幂等
- [ ] 3.9 实现打回后重新提交与审核轮次，验证：`uv run pytest tests/approval/test_workflow_round.py -q` 断言新增 `approval_request_revision` 与明细；若重新提交进入 V1 Agent 节点，再断言新增 `approval_agent_node_round` 记录，V0 不创建 Agent 轮次；原轮次、旧头体、节点、任务与判定保留，新轮次通过 `request_revision_id` 独立追踪
- [ ] 3.10 在模块 README 记录两条流程的 V0/V1、状态机、22 张自定义表（M1 建 20 张，M2 补 2 张）与 OFBiz 实体映射、运行命令，验证：文档命令可执行且与种子流程一致
- [ ] 3.11 验收人员与权限复用边界，验证：迁移未新增重复用户/部门/角色/权限表，审批接口同时校验脚手架功能权限与任务归属，人员变更后历史任务快照保持不变；单据编辑同时校验申请人、文档状态、修订版本与并发版本；`uv run pytest tests/approval/test_workflow_identity_permissions.py -q` 通过

## 4. 可选 Agent 节点与 L2.5

- [ ] 4.1 实现模型 Provider 抽象与默认关闭开关，验证：未配置模型或开关关闭时无模型/工具调用，`uv run pytest tests/approval/test_agent_disabled.py -q` 通过
- [ ] 4.2 将 Agent 作为 V1 可选节点接入工作流，Agent 只返回两态结构化节点结果，由工作流服务决定下一节点；关闭或失败时按 V0 基线继续；运行期间不创建人工任务、不等待人工输入；验证：`uv run pytest tests/approval/test_agent_workflow_node.py -q` 覆盖合法提交先基线后 Agent、`PASS` / `NOT_PASS` 路由到人工节点、Agent 失败不阻塞流程、运行中无人工任务、Agent 不直接调用或修改下一节点
- [ ] 4.3 实现只读工具白名单（供应商、历史发票、预算余额、制度检索），验证：`uv run pytest tests/approval/test_agent_tools.py -q` 覆盖越权拒绝与业务数据零变更
- [ ] 4.4 实现 Plan-and-Execute 证据计划与 Bounded ReAct 不确定复核：计划项输出 `PASS/FAIL/UNKNOWN/SKIPPED/ERROR`，硬规则不进 ReAct，复核最多 2–3 步与 1 次补计划；验证：`uv run pytest tests/approval/test_agent_loop.py -q` 覆盖计划执行、ReAct 触发、步数上限与循环检测原因码
- [ ] 4.5 实现预算、超时、结构化输出校验与失败降级，验证：`uv run pytest tests/approval/test_agent_budget.py -q` 与 `test_agent_degrade.py -q` 覆盖预算耗尽、超时、非法输出、模型/工具失败、`UNRESOLVED_UNCERTAINTY` 且不产生最终审批结论
- [ ] 4.6 （M2 补建两张 Agent 账本表）补建 `approval_agent_run`（含 `draft_actions`）与 `approval_agent_call` 并实现 Agent 运行记录、逐调用成本账本与基线/建议分离展示数据，验证：集成测试断言基线、Agent 建议与人工操作独立存储且互不覆盖；`approval_agent_call` 记录每次模型/工具调用、Token、价格版本、成本与预算预留，未知用量不按零处理；`approval_agent_run.draft_actions` 保存行动草稿但不写业务状态；`uv run pytest tests/approval/test_agent_record.py -q` 通过
- [ ] 4.7 在模块 README 记录 Agent 开关、预算配置、Plan/Bounded ReAct 策略、工具清单、两态路由与降级路径，验证：文档中配置项与实际环境变量一致
- [ ] 4.8 实现工具级 RAG：制度文本切块、Embedding、向量召回、引用溯源与无依据拒答；验证：`uv run pytest tests/approval/test_agent_rag.py -q` 覆盖命中引用、无召回不编造、注入文本按数据处理，记录 recall@k 与引用准确率
- [ ] 4.9 实现原生 Function Calling 与 JSON 动作协议双模式，两种模式共用工具契约、权限、预算、Trace 与降级；验证：`uv run pytest tests/approval/test_agent_tool_protocol.py -q` 覆盖两种模式与 Fake Provider 契约
- [ ] 4.10 实现 L2.5 行动草稿：生成审批意见、建议条件、建议路由、待办备注；草稿随节点结果保存，仅在 Agent 循环结束并进入人工节点后展示与确认，运行期间不等待人工输入；人工确认、编辑或拒绝后才执行正式操作；验证：`uv run pytest tests/approval/test_agent_draft.py -q` 覆盖草稿只读、运行中无确认入口、人工确认、`draft_ref` 记录与未确认零业务写入

## 5. Trace、流程审计与回放

- [ ] 5.1 实现 Trace 事件写入（判定、规则命中、Plan 项、ReAct 复核、Agent 动作、用量、终止、行动草稿、节点流转、任务分派、人工操作），验证：`uv run pytest tests/approval/test_trace.py -q` 断言事件有序、可按 Trace 标识检索，节点/任务/单据修订外键在存在时有效
- [ ] 5.2 实现两态建议、原因码、草稿确认与流程操作追溯，验证：测试断言每个原因码可定位规则/证据/版本，任务可定位来源节点与审批人规则，人工拒签可定位处理人与意见，草稿可定位来源 Agent 运行
- [ ] 5.3 实现静态回放（只读已存产物、零外部调用），验证：`uv run pytest tests/approval/test_replay.py -q` 覆盖一致回放与缺失产物差异报告，输入、规则/数据快照、Prompt/模型配置与 Trace 缺失或不匹配时输出差异，网络与工具调用被替换为失败仍可回放
- [ ] 5.4 实现 Trace 信息最小化检查，验证：测试断言不含密钥、令牌与完整敏感字段
- [ ] 5.5 在模块 README 记录回放命令与差异报告位置，验证：文档命令可执行并产出报告

## 6. 评测与迭代

- [ ] 6.1 实现指标计算（误放行率、PASS 率、NOT_PASS 率、人工复核工作量、不确定未解决率、判定准确率、P95、单均成本）与版本化报告，验证：`uv run pytest tests/approval/test_eval_metrics.py -q` 断言公式与分子分母，且不将 PASS 率表述为最终审批通过率
- [ ] 6.2 实现 PASS 证据门槛扫描，验证：扫描报告包含各档位误放行率、PASS 率与 NOT_PASS 复核率，并记录选用阈值及理由
- [ ] 6.3 实现同集同口径对照、策略对照与失败注入：比较基线、Plan、Plan + Bounded ReAct；报告 ReAct 使用率、不确定未解决率、成本与时延；注入工具超时、模型不可用、非法输出、预算耗尽、注入攻击与 ReAct 未解决；验证：`uv run pytest tests/approval/test_eval_injection.py -q` 通过
- [ ] 6.4 完成至少一次 badcase“假设→改动→复跑”回归闭环，验证：报告展示同集差异并保留无效迭代记录
- [ ] 6.5 生成首份留出集评测报告并记录复跑命令、退出码与数据/规则/模型版本，验证：使用报告版本复跑指标一致；报告声明合成数据与外推边界
- [ ] 6.6 在模块 README 记录评测命令、报告命名与版本清单引用方式，验证：文档命令可执行

## 7. 审批工作台

- [ ] 7.1 实现工作台接口（单据头/体保存、提交、作业状态、详情、流程时间线、我的待办、任务处理、行动草稿确认），复用脚手架认证、人员部门与 RBAC 响应上下文，验证：`uv run pytest tests/approval/test_api.py -q` 覆盖未认证拒绝、无功能权限拒绝、非任务处理人拒绝、草稿/已提交/已打回编辑规则、幂等重复提交、重复任务操作与未确认草稿零业务写入
- [ ] 7.2 实现前端列表、提交、详情、流程时间线与待办页面及路由，单据页采用一个页面包含单据头和单据体，采购/费用动态切换字段，验证：`cd frontend/web && pnpm type-check` 通过，`pnpm test` 中新增组件测试通过
- [ ] 7.3 实现五态展示（加载、空、错误重试、成功、无权限）、两态建议、Plan/ReAct 状态、基线/Agent/人工记录分区与行动草稿确认，验证：组件测试覆盖错误重试、两态建议、ReAct 状态、草稿接受/编辑/拒绝与人工操作渲染
- [ ] 7.4 完成页面与后端一致性走查，验证：启动前后端后提交两类预置样例，页面两态建议、流程状态、原因码、Plan/ReAct 状态、草稿确认、版本与接口记录一致并留存走查记录
- [ ] 7.5 在工作台 README 记录启动、账号、预置样例与走查步骤，验证：文档步骤逐条执行通过

## 8. 集成验收与证据

- [ ] 8.1 完成本地端到端审批验收：采购申请与费用报销分别走通 V0 基线和 V1 Agent 节点，验证：两条流程均留下完整实例、节点、任务、操作、Agent 轮次与 Trace 记录
- [ ] 8.2 完成本地异常路径验收：硬规则 `NOT_PASS`、不确定 ReAct 后 `NOT_PASS + UNRESOLVED_UNCERTAINTY`、人工复核改判、打回补充后重新提交、发起人撤回、L2.5 草稿接受/编辑/拒绝，验证：每种路径均有对应测试与审计记录，Agent 未直接执行最终操作
- [ ] 8.3 执行全量检查并记录命令、退出码与关键输出：`cd backend && uv run pytest -q`、`uv run ruff check`、`cd frontend/web && pnpm test`、`pnpm type-check`
- [ ] 8.4 完成独立只读审查，覆盖数据隔离、规则内核、工作流状态机、接口权限、工具边界、RAG、Function Calling、Trace/回放、两态评测与 L2.5 草稿，严重问题关闭后记录结论
- [ ] 8.5 建立能力→Requirement/Scenario→测试/命令→证据的追溯记录，声明未覆盖项与风险
- [ ] 8.6 运行 `openspec validate establish-approval-specifications --strict --no-interactive` 与 `openspec validate --all --strict --no-interactive`，均通过并记录输出

## Workflow follow-up

- 按评审结论完成规格同步与归档，归档后更新追溯链接。
- 归档不等于部署；部署、Docker、CI 与依赖升级另立变更并单独批准。
