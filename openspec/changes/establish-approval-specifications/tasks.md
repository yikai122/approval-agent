# Tasks

> 工作目录：后端命令在 `backend/` 执行，前端命令在 `frontend/web/` 执行，OpenSpec 命令在仓库根执行。未实际执行的命令不得勾选，未覆盖项须在交付说明中列出。

## 1. 范围确认与数据底座

- [ ] 1.1 确认本变更的 L2 实施授权与未决项（LLM 提供方、依赖引入方式），把批准结论与日期记录到本文件验收记录；无当次明确批准不得进入实施
- [ ] 1.2 在 `backend/app/plugin/approval/` 建立模块骨架与原因码常量，验证：`cd backend && uv run python -c "from app.plugin.approval import reason_codes"` 成功，`uv run ruff check app/plugin/approval` 通过
- [ ] 1.3 实现 OFBiz 快照导入脚本与数据清单（来源、许可证、快照标识、校验和），验证：固定快照复跑两次得到相同校验和，`cd backend && uv run pytest tests/approval/test_import.py -q` 通过
- [ ] 1.4 实现合成生成器（只产出业务事实、固定种子可复跑、困难模式参数化），验证：`uv run pytest tests/approval/test_generator.py -q` 通过，且生成结果不含结论/原因码字段、固定种子两次输出哈希一致
- [ ] 1.5 实现独立真值脚本、人工抽检清单与调试/留出集划分，验证：`uv run pytest tests/approval/test_truth_split.py -q` 通过，抽检覆盖率不低于 10%，留出集未被调试脚本引用
- [ ] 1.6 生成数据质量报告与版本清单（生成器版本、种子、真值版本、划分、校验和），验证：清单字段齐全、报告可由同一清单复跑生成；在 `backend/app/plugin/approval/README.md` 记录导入与再生成命令并逐条执行通过
- [ ] 1.7 独立审查数据与真值隔离设计（生成器与真值是否真正解耦、留出集是否泄漏），严重问题关闭后记录审查结论

## 2. 判定内核与持久化

- [ ] 2.1 新增六张业务表（`approval_request`、`approval_job`、`approval_decision`、`approval_agent_run`、`approval_trace_event`、`approval_review`）与命名唯一索引，生成并应用迁移，验证：`uv run main.py upgrade --env=dev` 成功、幂等键重复插入被数据库拒绝；新增迁移测试通过
- [ ] 2.2 实现输入校验规则（必填字段、金额、币种），验证：`uv run pytest tests/approval/test_decision_input.py -q` 覆盖缺失字段与非法取值路径
- [ ] 2.3 实现供应商归一化与候选匹配（唯一命中、多义、未找到），验证：`uv run pytest tests/approval/test_decision_vendor.py -q` 通过
- [ ] 2.4 实现限额、预算、重复发票与拆单检测，验证：`uv run pytest tests/approval/test_decision_rules.py -q` 覆盖超限、等于限额、余额边界、重复与拆单模式
- [ ] 2.5 实现三档聚合与原因码输出，验证：`uv run pytest tests/approval/test_decision_aggregate.py -q` 覆盖三档优先级与相同输入结果可复现
- [ ] 2.6 实现判定结果持久化与按审批单检索，验证：集成测试断言版本、规则命中、候选、原因码与 Trace 标识可查；`uv run pytest tests/approval/test_decision_persist.py -q` 通过
- [ ] 2.7 在模块 README 记录规则顺序、原因码表与判定命令，验证：文档中命令逐条可执行通过

## 3. 受控 Agent

- [ ] 3.1 实现模型 provider 抽象与默认关闭开关，验证：未配置模型或开关关闭时无模型/工具调用，`uv run pytest tests/approval/test_agent_disabled.py -q` 通过
- [ ] 3.2 实现只读工具白名单（供应商、历史发票、预算余额、制度检索），验证：`uv run pytest tests/approval/test_agent_tools.py -q` 覆盖越权拒绝与业务数据零变更
- [ ] 3.3 实现单步循环、Observation 规范化截断与步数/重复动作终止，验证：`uv run pytest tests/approval/test_agent_loop.py -q` 覆盖步数上限与循环检测原因码
- [ ] 3.4 实现预算、超时、结构化输出校验与失败降级，验证：`uv run pytest tests/approval/test_agent_budget.py -q` 与 `test_agent_degrade.py -q` 覆盖预算耗尽、超时、非法输出、模型/工具失败
- [ ] 3.5 实现 Agent 运行记录与基线/建议分离展示数据，验证：集成测试断言三者独立存储且互不覆盖；`uv run pytest tests/approval/test_agent_record.py -q` 通过
- [ ] 3.6 在模块 README 记录 Agent 开关、预算配置、工具清单与降级路径，验证：文档中配置项与实际环境变量一致

## 4. Trace 与回放

- [ ] 4.1 实现 Trace 事件写入（判定、规则命中、Agent 动作、用量、终止），验证：`uv run pytest tests/approval/test_trace.py -q` 断言事件有序、可按 Trace 标识检索
- [ ] 4.2 实现结论与原因码的证据追溯，验证：测试断言每个原因码可定位规则、证据引用与版本
- [ ] 4.3 实现静态回放（只读已存产物、零外部调用），验证：`uv run pytest tests/approval/test_replay.py -q` 覆盖一致回放与缺失产物差异报告，网络与工具调用被替换为失败仍可回放
- [ ] 4.4 实现 Trace 信息最小化检查，验证：测试断言不含密钥、令牌与完整敏感字段
- [ ] 4.5 在模块 README 记录回放命令与差异报告位置，验证：文档命令可执行并产出报告

## 5. 评测与迭代

- [ ] 5.1 实现指标计算（误放行率、自动通过率、人工覆盖率、准确率、P95、单均成本）与版本化报告，验证：`uv run pytest tests/approval/test_eval_metrics.py -q` 断言公式与分子分母
- [ ] 5.2 实现证据门槛扫描，验证：扫描报告包含各档位误放行率与自动通过率，并记录选用阈值及理由
- [ ] 5.3 实现同集同口径对照与失败注入，验证：报告注明同一数据版本；注入工具超时、模型不可用、非法输出、预算耗尽与注入攻击后行为可查；`uv run pytest tests/approval/test_eval_injection.py -q` 通过
- [ ] 5.4 完成至少一次 badcase“假设→改动→复跑”回归闭环，验证：报告展示同集差异并保留无效迭代记录
- [ ] 5.5 生成首份留出集评测报告并记录复跑命令、退出码与数据/规则/模型版本，验证：使用报告版本复跑指标一致；报告声明合成数据与外推边界
- [ ] 5.6 在模块 README 记录评测命令、报告命名与版本清单引用方式，验证：文档命令可执行

## 6. 审批工作台

- [ ] 6.1 实现工作台接口（提交、作业状态、详情、人工复核），复用脚手架认证与响应信封，验证：`uv run pytest tests/approval/test_api.py -q` 覆盖未认证拒绝、无权限复核、幂等重复提交
- [ ] 6.2 实现前端列表、提交与详情页面及路由，验证：`cd frontend/web && pnpm type-check` 通过，`pnpm test` 中新增组件测试通过
- [ ] 6.3 实现五态展示（加载、空、错误重试、成功、无权限）与基线/Agent/人工三方记录展示，验证：组件测试覆盖错误重试与三方记录渲染
- [ ] 6.4 完成页面与后端一致性走查，验证：启动前后端后提交预置样例，页面结论、原因码、版本与接口记录一致并留存走查记录
- [ ] 6.5 在工作台 README 记录启动、账号、预置样例与走查步骤，验证：文档步骤逐条执行通过

## 7. 集成验收与证据

- [ ] 7.1 执行全量检查并记录命令、退出码与关键输出：`cd backend && uv run pytest -q`、`uv run ruff check`、`cd frontend/web && pnpm test && pnpm type-check`
- [ ] 7.2 执行端到端演示：提交预置样例，确认 Agent 默认关闭时零模型调用、开启后边界单可降级、回放与评测命令可复跑，留存输出与截图
- [ ] 7.3 完成独立只读审查，覆盖数据隔离、规则内核、接口权限、工具边界、Trace/回放与评测口径，严重问题关闭后记录结论
- [ ] 7.4 建立能力→Requirement/Scenario→测试/命令→证据的追溯记录，声明未覆盖项与风险
- [ ] 7.5 运行 `openspec validate establish-approval-specifications --strict --no-interactive` 与 `openspec validate --all --strict --no-interactive`，均通过并记录输出

## Workflow follow-up

- 按评审结论完成规格同步与归档，归档后更新追溯链接。
- 归档不等于部署；部署、Docker、CI 与依赖升级另立变更并单独批准。
