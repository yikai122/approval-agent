# 文档索引

| 项目 | 内容 |
|---|---|
| 版本 | v1.0 |
| 状态 | 生效 |
| 作用 | `docs/` 的唯一入口：文档路由、真源边界、写作规范 |

> 当前代码处于 7 模块骨架阶段（见 [module-design.md](./module-design.md)）。`docs/` 下的契约与设计文档描述**目标状态或迁移前状态**，按模块迁入实现时逐节对齐；接口文档暂不能与运行结果直接对照。

## 1 阅读顺序

1. 先读本索引与第 3 节真源矩阵，确认问题属于哪一类。
2. 接口、表结构、安全、模块边界 → 读对应契约文档。
3. 某个能力做不做、什么条件才做 → 读 [scope/](./scope/README.md)。
4. 某个设计为什么这样实现 → 读对应设计文档（当前暂居 `docs/` 根目录，见第 4 节）。
5. 需要背景资料 → 读 `docs/external/`（本地参考，不入库、不作验收）。

## 2 文档地图

| 文档 | 回答的问题 | 是否真源 | 当前状态 |
|---|---|---|---|
| [api.md](./api.md) | 接口路径、方法、请求、响应、错误码 | 是 | 目标契约，待随迁移对齐 |
| [db-design.md](./db-design.md) | 表、列、索引、约束与迁移规范 | 是 | 生效 |
| [security.md](./security.md) | 认证、会话、CSRF、密码与权限边界 | 是 | 目标基线 |
| [module-design.md](./module-design.md) | 7 模块边界、依赖方向、表/URL/权限归属 | 是 | 生效（骨架已落地） |
| [scope/README.md](./scope/README.md) | 每个模块做什么、什么条件才做、什么不做 | 是（范围） | 草案 |
| [credential-policy.md](./credential-policy.md) | 密码与凭据策略细则 | 否 | 待并入 `security.md` |
| [org-design.md](./org-design.md) | 组织、岗位怎么建模 | 否 | 设计参考 |
| [permission-design.md](./permission-design.md) | 角色、权限码、数据范围怎么实现 | 否 | 设计参考 |
| [audit-design.md](./audit-design.md) | 审计采集、查询、保留怎么实现 | 否 | 设计参考 |
| [workflow-config-design.md](./workflow-config-design.md) | 流程定义、节点、条件怎么配置 | 否 | 设计参考 |
| [workflow-schema-refactor.md](./workflow-schema-refactor.md) | 一次表结构重构的记录 | 否 | 历史，待归档 `adr/` |
| [reference-implementations.md](./reference-implementations.md) | 参考实现的取舍对比 | 否 | 背景，待移入 `design/` |
| [auth-module-audit-2026-12-13.md](./auth-module-audit-2026-12-13.md) | 认证模块历史审计结论 | 否 | 历史，待归档 `audits/` |
| [sys-audit-2026-12-13.md](./sys-audit-2026-12-13.md) | 系统管理历史审计结论 | 否 | 历史，待归档 `audits/` |
| [audit-module-audit-2026-12-13.md](./audit-module-audit-2026-12-13.md) | 审计模块历史审计结论 | 否 | 历史，待归档 `audits/` |

## 3 真源矩阵

| 事实 | 只能写在这里 | 其他文档 |
|---|---|---|
| 接口路径与字段 | `api.md` + 代码 | 只引用，不复制 |
| 表、列、索引、迁移 | `db-design.md` + Flyway 迁移 | 只引用，不复制 |
| 认证与会话语义 | `security.md` + 安全配置 | 只引用，不复制 |
| 模块边界与依赖 | `module-design.md` + `ModuleStructureTest` | 只引用，不复制 |
| 做什么 / 不做什么 | `scope/` | 契约文档不写范围结论 |
| 为什么这样选 | `adr/`（规划中） | 设计文档可引用 |

## 4 目录规划

目标结构：

```text
docs/
├── README.md          本索引
├── api.md             接口契约
├── db-design.md       数据契约
├── security.md        安全基线
├── module-design.md   模块设计
├── architecture.md    架构与部署（待建）
├── scope/             范围六册（已建）
├── design/            详细设计（待建，现有设计文档暂居根目录）
├── adr/               决策记录（待建）
└── audits/            历史审计（待建）
```

迁移期间，`design/`、`adr/`、`audits/` 尚未建立，对应的旧文件仍在 `docs/` 根目录，状态见第 2 节。文件改名或移动时，同步更新本索引与 `scope/` 的链接。

## 5 外部资料边界

- `docs/external/` 已在 `.gitignore` 中忽略，只保留本地，不提交、不推送。
- 岗位与面试相关资料（`docs/external/job/`）**继续留在外部**，不作为工程文档。
- `docs/external/scope/` 的旧六册按旧包划分，已被 [scope/](./scope/README.md) 取代，只作历史背景。
- 外部资料不参与验收；与 `docs/` 冲突时，以 `docs/` 和代码为准。

## 6 写作规范

每篇文档头部使用统一元数据表：

```markdown
| 项目 | 内容 |
|---|---|
| 文档编号 | SCOPE-XXX-001 |
| 版本 | v1.0 |
| 状态 | 草案 / 生效 / 废止 |
| 真源 | 是 / 否 |
| 上游 | 依赖的文档 |
| 更新触发 | 什么情况下必须改这篇 |
```

- 中文写作，标题层级不超过 4 级。
- 一个事实只写一处；其他地方用链接引用。
- 文档状态必须显式标注，避免把历史记录当现行契约。
- 相对链接必须能在仓库内解析。

## 7 维护规则

1. 新增文档先更新本索引，再写正文。
2. 契约变更时，同步检查 `scope/` 是否需要调整范围结论。
3. 历史记录只追加，不改写；作废文档保留并标 `废止`，不直接删除。
4. 迁移代码时，逐模块把对应契约从“目标”改为“现行”。
