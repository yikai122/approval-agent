# ADR-0002 按 7 个模块划分服务端代码

| 项目 | 内容 |
|---|---|
| 状态 | 已采纳 |
| 日期 | 2026-12-13 |
| 相关 | [module-design.md](../module-design.md)、[scope/README.md](../scope/README.md) |

## 背景

旧结构按技术关注点切成 10 个顶层包（`approval`、`audit`、`auth`、`bootstrap`、`common`、`config`、`reference`、`security`、`system`、`workflow`）。按源码 import 统计，跨包依赖 31 条，其中 6 对是双向的：

- `approval ↔ workflow`：运行态表 `work_effort_*` 放在单据包，引擎反向依赖单据；
- `auth ↔ system`：认证控制器调用系统服务，系统服务又调用会话吊销；
- `auth ↔ security`、`system ↔ security`、`config ↔ security`：会话、过滤器、配置属性跨包互引；
- `common ↔ audit`：内核包反向依赖审计。

## 决策

按业务能力划分为 7 个模块，主类留在根包：

```text
com.approval
├── ApprovalApplication.java
├── common        OPEN
├── platform      OPEN
├── identity
├── masterdata
├── workflow
├── order
└── integration
```

依赖方向固定为：

```text
common ← platform ← identity ← workflow ← order ← integration
                        ↑
                   masterdata
```

跨模块只允许依赖对方的 `contract` 包。

## 后果

- `approval ↔ workflow`、`auth ↔ system` 两处结构性循环在模块层面消失。
- `common` 不再反向依赖业务模块；当前用户通过 `platform.spi.CurrentActorProvider` 反转获取。
- 迁移需要重写跨模块调用点（如单据读取流程解析结果、流程读取用户与部门），不能只搬文件。
- 所有业务模块必须显式设计 `contract`，内部 `service`、`entity`、`mapper` 不再对外。

## 备选方案

| 方案 | 不采用的原因 |
|---|---|
| 按层拆（RuoYi 的 admin/framework/system/common） | 正是当前问题的来源，技术关注点会继续互相依赖 |
| 按能力域拆 12 册以上 | 当前业务只有“单据 + 流程 + 身份 + 主数据”，拆细会得到空壳模块 |
| 保留旧结构只做局部解耦 | 6 对双向依赖只能逐对修，缺少统一约束，容易回潮 |
