# 数据库表结构规范

对齐 `docs/external/dbdd.md` 的约定，适用于本项目所有新建表与已有表的改造。

## 1. 命名

| 对象 | 约定 | 示例 |
|---|---|---|
| 系统表 | `sys_<entity>` | `sys_user` |
| 审批业务表 | `approval_<entity>` | `approval_request` |
| 主键 | `id`，`bigserial` | `id` |
| 全局标识 | `uuid`，`varchar(36)`，唯一 | `uuid` |
| 外键 | `<entity>_id` | `flow_version_id` |
| 业务编码 | `code` | `approval_flow.code` |
| 业务单号 | `request_no` | `approval_request.request_no` |
| 版本/轮次/尝试 | `version_no` / `round_no` / `attempt_no` | `revision_no` |
| 启用停用 | 整数 `status`（0 启用、1 停用） | `approval_flow.status` |
| 运行状态 | 字符串 `status` / `state` | `approval_instance.current_state` |
| 备注 | `description` | `approval_flow.description` |
| JSON | 语义名，无后缀 | `definition_snapshot` |
| 审计时间 | `created_time` / `updated_time` / `deleted_time` | — |
| 运行时间 | `started_at` / `finished_at` / `decided_at` | — |
| 唯一约束 | `uq_<table>_<fields>` | `uq_sys_user_username` |
| 索引 | `ix_<table>_<fields>` | `ix_approval_task_assignee_status` |
| 外键 | `fk_<table>_<field>` | `fk_approval_task_assignee_user_id` |

## 2. 通用字段（所有业务表）

| 字段 | 类型 | 约束 | 含义 |
|---|---|---|---|
| `id` | `bigserial` | 主键 | 代理主键 |
| `uuid` | `varchar(36)` | 非空、唯一，默认 `gen_random_uuid()::text` | 全局标识 |
| `is_deleted` | `boolean` | 非空，默认 `false` | 软删除标记 |
| `created_time` | `timestamptz` | 非空，默认 `now()` | 创建时间 |
| `updated_time` | `timestamptz` | 非空，默认 `now()` | 更新时间 |
| `deleted_time` | `timestamptz` | 可空 | 删除时间 |
| `created_id` | `bigint` | 可空 | 创建人，逻辑指向 `sys_user.id` |
| `updated_id` | `bigint` | 可空 | 更新人 |
| `deleted_id` | `bigint` | 可空 | 删除人 |

- 软删除必须同时写 `is_deleted`、`deleted_time`、`deleted_id`；MyBatis-Plus 只维护 `is_deleted`，另外两个字段由 `markDeleted` 显式更新。
- 关联表（如 `sys_user_role`）不继承通用字段，只保留两侧外键。
- 审计/事件类表（`sys_audit_log`、`approval_action_record`、`approval_trace_event`）只追加，不更新。

## 3. 类型

| 逻辑类型 | PostgreSQL | 说明 |
|---|---|---|
| 主键 / 外键 | `bigint` | 自增用 `bigserial` |
| 编码 / 状态 / 类型 | `varchar(n)` | 显式限长 |
| 长文本 | `text` | 说明、意见、正文 |
| 金额 | `numeric(18,2)` | 禁止浮点 |
| 成本 / 单价 | `numeric(18,6)` | Token 单价、调用成本 |
| 布尔 | `boolean` | 标记位 |
| 时间 | `timestamptz` | 统一 UTC 存储 |
| 日期 | `date` | 发票日期、生效区间 |
| JSON | `jsonb` | 快照、配置、证据 |

- 枚举用稳定字符串或整数，不使用数据库原生 `ENUM`。
- 所有列写清 `nullable`、默认值与注释。

## 4. 外键与删除策略

| 场景 | 策略 |
|---|---|
| 审计、历史、引用记录 | `RESTRICT` |
| 可选引用（如 `current_revision_id`） | `SET NULL` |
| 纯从属明细（如单据行） | `CASCADE` |

## 5. 本项目约定

- Flyway 迁移只增不改：已发布的 `V1`、`V2` 不得修改，结构变更一律新增 `V3+`。
- 时间字段在 Java 实体中映射为 `createdTime` / `updatedTime`，对外 DTO 可保留 `createdAt` 等展示名。
- 公共字段由 `BaseEntity` + `AuditFieldHandler` 自动填充，业务代码不手写 `uuid` 与时间戳。
- 自定义 SQL 必须显式追加 `is_deleted = false`，逻辑删除字段由 MyBatis-Plus 全局配置维护。
- 部分索引的谓词从 `deleted = 0` 迁移到 `is_deleted = false`；删除列会连带删除依赖索引，迁移时需重建。
