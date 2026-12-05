# Agent 协作入口

> 本项目采用 OpenSpec 原生 `spec-driven` 流程（官方文档：https://openspec.dev/docs ）。
> 产品行为以 `openspec/specs/` 与活动变更的 delta specs 为唯一真源；本文件只规定协作与文档规矩，不承载需求正文。

## 1. 流程

按官方 Explore → Propose → Review → Apply → Archive 推进，不自建流程阶段：

1. 需求不清先 Explore；明确后用原生技能/CLI 创建变更（`/openspec-propose`、`openspec new change`），不手工预建 `openspec/changes/<name>/` 或空产物。
2. 产物分工：`proposal.md` 写为什么做、目标/非目标与影响；`specs/<capability>/spec.md` 写行为契约；`design.md` 写方案、风险与回滚；`tasks.md` 写可验收步骤。
3. 生成产物不等于批准；L2 变更须当次明确确认后才能 Apply。
4. 实现与验证完成后才可 sync/archive；CLI 的 planning complete 不代表功能完成。

禁止改造官方 schema、模板、元数据与目录结构；校验以 `openspec` CLI 返回为准。

## 2. 文档分工

| 内容 | 唯一位置 |
|---|---|
| 当前行为 | `openspec/specs/<capability>/spec.md` |
| 本次行为增量 | `openspec/changes/<name>/specs/<capability>/spec.md` |
| 目标、范围与影响 | 同一变更的 `proposal.md` |
| 方案、风险与回滚 | 同一变更的 `design.md` |
| 实施步骤 | 同一变更的 `tasks.md` |
| 项目上下文与产物规则 | `openspec/config.yaml` |
| 工程外部参考 | `docs/external/` |

- 不维护平行需求文档、任务卡、模板库或独立 ADR 目录；一个事实只维护一处。
- `docs/external/` 只是外部参考，不是需求真源，不参与审批、验收或完成判定。
- 文档使用中文，保留 OpenSpec 原生标题与 SHALL/MUST 等关键字。
- 文档检查、`openspec validate`、实现验收与上线是不同结论，不互相代替。

## 3. 数据与合规红线

- 数据只用：Apache OFBiz（Apache-2.0）表结构与演示种子、公开制度文本、本地合成审批单。
- 不抓取网站、不绕过验证码/登录/限流、不用代理池对抗封禁。
- 不提交密钥、凭据、真实企业数据或个人敏感信息。
- 合成数据必须显式标记，不得冒充真实数据；调试集与留出集分离。

## 4. 授权级别

| 级别 | 范围 | 权限 |
|---|---|---|
| L0 机械 | 格式、词条、样式、测试脚手架 | 当次范围内直接实施 |
| L1 业务 | service、executor、受控 Agent、页面逻辑 | 经确认的变更范围内实施 |
| L2 高风险 | 数据模型、迁移、接口、权限、规则内核、评测口径/真值、依赖、CI、Docker | 方案与影响面经当次明确确认后实施 |

未经当次确认，不得提交、推送、部署、轮换凭据或改写 Git 历史。

## 5. 校验命令

```bash
openspec list --json
openspec validate <change-name> --strict --no-interactive
openspec validate --all --strict --no-interactive
```

实现阶段的后端/前端测试命令在对应变更的 `tasks.md` 中记录实际可用命令、退出码与关键输出。
