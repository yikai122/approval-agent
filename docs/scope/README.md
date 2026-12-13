# 范围档位（七册）

| 项目 | 内容 |
|---|---|
| 文档编号 | SCOPE-INDEX-001 |
| 版本 | v1.0 |
| 状态 | 生效 |
| 真源 | 是（范围结论） |
| 上游 | [module-design.md](../module-design.md) |
| 更新触发 | 模块划分或能力档位变化 |

> 本目录回答“每个模块做什么、什么条件才做、什么不做”，按模块分册。它不记录实现进度，也不承担验收；“必做”不等于“已实现”，完成状态以代码、测试与迁移为准。
>
> 岗位与面试相关资料仍在 `docs/external/job/`，不进本目录。

## 1 三档口径

每个能力项只能落在其中一档，没有第四种状态。各分册的能力域按 **必做 → 按需引入 → 不做** 顺序排列，每个能力域的第一张表即必做表：

| 档位 | 含义 | 表内写什么 |
|:---:|---|---|
| 必做 | 缺少任一项，闭环、权限边界、可复现性或成本控制会出现结构性缺口 | 本项目做法与必要说明 |
| 按需引入 | 当前不做；只有出现明确触发条件才引入，不能因为“业界常见”就直接做 | 引入条件、最小实现与回滚边界 |
| 不做 | 当前范围内不生成代码任务，也不进入需求、规格或验收口径 | 一句不做的理由与替代边界 |

## 2 七册

| 分册 | 覆盖能力域 | 对应模块 | 表前缀 | URL 前缀 |
|---|---|---|---|---|
| [scope-identity.md](./scope-identity.md) | 登录、认证因子、验证码锁定、会话、密码、账号生命周期、用户、组织、角色权限、最小权限、数据范围、岗位、登录日志视图、请求安全边界 | `identity` | `sys_user*`、`sys_role*`、`sys_permission`、`sys_dept`、`sys_post` 及关联表、`sys_login_log`、`sys_user_session` | `/api/auth`、`/api/users`、`/api/roles`、`/api/depts` |
| [scope-platform.md](./scope-platform.md) | 审计采集/查询/导出/保留、字典、参数、TraceId、调度与后台任务、通知与消息、时间与时区 | `platform` | `sys_audit_log`、`sys_dict_*`、`sys_config` | `/api/dict`、`/api/config`、`/api/audit` |
| [scope-masterdata.md](./scope-masterdata.md) | 供应商、预算、政策、发票的引用、校验、同步、变更审计与数据质量 | `masterdata` | `md_*` | `/api/reference` |
| [scope-workflow.md](./scope-workflow.md) | 流程定义与版本、节点与参与者、条件与路由、审批人解析、运行态、终态、并发幂等、审计轨迹 | `workflow` | `workflow_*` | `/api/workflows` |
| [scope-order.md](./scope-order.md) | 单据类型、头体金额、草稿提交修订、单号状态、参考数据、预审、可见性、附件、单据审计与时间线 | `order` | `order_po_*`、`order_exp_*` | `/api/orders/{docType}` |
| [scope-integration.md](./scope-integration.md) | Agent 调用时机、传输字段、回调写回、重试幂等、超时降级、服务间鉴权、调用日志与审计、成本汇总 | `integration` | `agent_*` | `/api/integrations` |
| [scope-agent.md](./scope-agent.md) | 模型与推理、提示词与结构化输出、上下文与记忆、工具调用与检索（工具级 RAG）、控制循环与编排、运行与可靠性、安全与护栏、可观测与成本、评测与迭代、知识点体系 | `agent/`（表由 `integration` 写入） | `agent_*` | `POST /agent/v1/reviews`（内网） |

`common` 是内核契约，主类在根包；两者不承载业务能力，不单独立册。表名以 [db-design.md](../db-design.md) 与已执行迁移为准。

## 3 册间边界

- `scope-identity.md` 只定“谁有权看、有权管”，不定“谁审谁”。
- `scope-platform.md` 只定审计、字典、参数等平台能力，不写业务规则。
- `scope-masterdata.md` 只定主数据的引用与校验，不写单据、不做审批。
- `scope-workflow.md` 只定流程本身，不认识单据类型与金额。
- `scope-order.md` 只定单据与审批编排，流转与终态在 workflow 册。
- `scope-integration.md` 只定外部调用与回写，不持有业务状态，不定义 Agent 内部能力。
- `scope-agent.md` 只定 Agent 服务内部能力，不写 spring 侧调用、回写与展示契约。

## 4 与外部文档的关系

- 旧 `docs/external/scope/` 按旧包（`system`、`approval`、`auth`、`audit`）划分，已被本目录取代，只作历史背景。
- `docs/external/` 整体不入库；本目录是仓内正式文档，参与评审与验收口径。

## 5 维护规则

1. 新增能力先归模块，再定档位；一个能力只能落一档。
2. 档位口径变动只改第 1 节，不在各分册逐条重写。
3. 模块划分调整时，同步更新第 2 节的映射与各分册文件名。
4. 本目录不写实现进度、测试命令与验收证据。
