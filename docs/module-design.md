# 模块设计（目标结构）

| 项目 | 内容 |
|---|---|
| 文档 | Spring 服务模块划分 |
| 状态 | 生效（结构已定、实现待迁） |
| 约束 | 单 Maven 模块、单部署单元，用包表达模块 |

## 1 目标结构

```text
com.approval
├── ApprovalApplication.java      根包，唯一入口，不属于任何模块
├── common/        OPEN   内核契约：共享数据结构与异常
├── platform/      OPEN   技术平台：持久化 / Web / 审计 / 字典参数
├── identity/             身份与权限：登录 / 会话 / 用户 / 角色 / 组织
├── masterdata/           主数据：供应商 / 预算 / 政策 / 发票（只读）
├── workflow/             流程引擎：定义 / 运行态 / 条件 / 路由
├── order/                单据域：单据 + 审批编排
└── integration/          外部集成：Agent 客户端与回调
```

模块内部的通用分层（迁移时按需建立）：

```text
<module>/
├── contract/       跨模块契约，带 @NamedInterface("contract")
├── controller/     REST 入口
├── service/        用例编排，事务边界
├── domain/         状态机与纯业务规则
├── entity/         表映射
├── mapper/         SQL
└── dto/            对外视图
```

## 2 依赖方向

```text
common ← platform ← identity ← workflow ← order ← integration
                        ↑
                   masterdata
```

硬规则：

1. `common` 不依赖任何 `com.approval.*`。
2. `platform` 只依赖 `common`；需要当前操作人时使用 `platform.spi.CurrentActorProvider`，
   由 `identity` 实现，禁止反向依赖。
3. `workflow` 不依赖 `order`、`masterdata`。
4. `order` 不依赖 `integration`：`order` 定义出站端口，`integration` 提供实现。
5. 跨模块只能依赖对方的 `contract` 包，禁止访问 `entity`、`mapper`、`service`。

模块与资源的归属：

| 模块 | 表前缀/表名 | URL 前缀 | 权限码前缀 |
|---|---|---|---|
| identity | `sys_user*`、`sys_role*`、`sys_permission`、`sys_dept`、`sys_post`、`sys_user_role`、`sys_user_post`、`sys_role_permission`、`sys_role_dept`、`sys_login_log`、`sys_password_history`、`sys_user_session` | `/api/auth`、`/api/users`、`/api/roles`、`/api/depts` | `system:user:*` 等 |
| platform | `sys_audit_log`、`sys_dict_*`、`sys_config` | `/api/dict`、`/api/config`、`/api/audit` | `system:dict:*` 等 |
| masterdata | `approval_ref_*` | `/api/masterdata` | `masterdata:*` |
| workflow | `workflow_*`、`work_effort_*` | `/api/workflows` | `workflow:*` |
| order | `order_po_*`、`order_exp_*` | `/api/orders/{docType}` | `order:po:*`、`order:exp:*` |
| integration | `agent_job`、`agent_round`、`agent_decision`、`agent_run`、`agent_call`、`agent_trace_event` | `/api/integrations` | 内部调用 |

> 表名以 [db-design.md](./db-design.md) 与已执行迁移为准；目标结构与迁移批次见 [design/table-refactor.md](./design/table-refactor.md)。单据按类型分表（`order_<docType>_<header|line|revision>`），Agent 表用 `agent_` 前缀而不是 `int_`。

## 3 Spring Boot 约定

- 主类固定在 `com.approval`，7 个模块都是它的直接子包，组件扫描自动覆盖。
- `@Mapper` 由 MyBatis starter 按根包扫描，不需要 `@MapperScan`。
- `spring.main.allow-circular-references` 保持默认 `false`，模块间 Bean 环会在启动时直接失败。
- Flyway 保持单一迁移历史，不按模块拆 `locations`。
- 打包仍是单个可执行 jar，不拆 Maven 多模块。

## 4 边界校验

`pom.xml` 已引入 Spring Modulith 1.4.14（BOM + `starter-core` + `starter-test`）。

- `common`、`platform` 声明为 `@ApplicationModule(type = OPEN)`。
- `identity`、`masterdata`、`workflow`、`order`、`integration` 为默认封闭模块。
- 各 `contract` 子包声明 `@NamedInterface("contract")`。
- `ModuleStructureTest` 调用 `ApplicationModules.of(ApprovalApplication.class).verify()`，
  当前 `@Disabled`，迁移完成后启用。

## 5 当前状态

- 已删除旧的 `approval / audit / auth / bootstrap / config / reference / security / system` 包及其测试。
- 已建立 7 个模块的 `package-info.java` 与子包占位。
- 尚无任何 Service、Controller、实体与契约接口，应用不可运行。
- 旧代码完整保存在提交 `002dab3`（已推送 `origin/spring`）。

## 6 后续步骤

1. 按 `common → platform → identity → masterdata → workflow → order → integration` 顺序迁入实现。
2. 每迁完一个模块，补 `contract` 接口，并让调用方只依赖契约。
3. 全部迁完后启用 `ModuleStructureTest`，并补 ArchUnit 规则约束模块内分层。
