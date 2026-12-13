# 审批系统数据库设计

| 项目 | 内容 |
|---|---|
| 文档 | 数据库设计（仓内规格） |
| 版本 | v2.0 |
| 日期 | 2026-12-13 |
| 依据 | `spring/src/main/resources/db/migration` 中当前工作区的 V1–V40 |
| 维护方式 | 表结构变更必须同时改本文件与迁移文件 |

> 本文覆盖 V1–V40 已建的 37 张表，以及 4 张仅设计未建的 Agent 表（共 41 张）。
> 单据按类型分表（`order_po_*` / `order_exp_*`）；workflow、masterdata、Agent 表名已在 V36–V39 切换。
> 身份与权限层的字段扩展与新增表以 [permission.md](./design/permission.md) 为设计依据；本文件是字段级规格。
> 表结构以本文与 Flyway 迁移为准；`docs/external/` 下的文档只作本地参考，不随仓库提交。

## 1 总览

### 1.1 分层

| 层 | 表 | 数量 | 归属模块 | 职责 |
|---|---|---|---|---|
| 身份与权限 | `sys_user`、`sys_dept`、`sys_post`、`sys_role`、`sys_permission`、`sys_user_role`、`sys_user_post`、`sys_role_permission`、`sys_role_dept`、`sys_login_log`、`sys_user_session` | 11 | `identity` | 登录、组织、授权与数据范围 |
| 基础数据 | `sys_audit_log`、`sys_dict_type`、`sys_dict_data`、`sys_config` | 4 | `platform` | 审计、字典与参数 |
| 单据（采购） | `order_po_header`、`order_po_line`、`order_po_revision` | 3 | `order` | 采购申请头、体与修订 |
| 单据（报销） | `order_exp_header`、`order_exp_line`、`order_exp_revision` | 3 | `order` | 费用报销头、体与修订 |
| 流程定义 | `workflow_definition`、`workflow_version`、`workflow_version_node`、`workflow_transition` | 4 | `workflow` | 流程定义、版本、节点顺序与流转 |
| 节点库 | `workflow_node_template`、`workflow_node_rule` | 2 | `workflow` | 可跨流程复用的节点定义与办理人规则 |
| 流程运行 | `workflow_instance`、`workflow_node_instance`、`workflow_task`、`workflow_action` | 4 | `workflow` | 实例、节点实例、任务与操作流水 |
| Agent | `agent_job`、`agent_round`（已建）；`agent_decision`、`agent_run`、`agent_call`、`agent_trace_event`（设计未建） | 6 | `integration` | Agent 预审作业、判定、运行与审计 |
| 主数据 | `md_vendor`、`md_invoice`、`md_budget`、`md_policy` | 4 | `masterdata` | 供应商、发票、预算、制度只读参考 |

### 1.2 关系图

```mermaid
erDiagram
  sys_dept ||--o{ sys_dept : "parent_id"
  sys_dept ||--o{ sys_user : "dept_id"
  sys_post ||--o{ sys_user_post : "post_id"
  sys_user ||--o{ sys_user_post : "user_id"
  sys_dict_type ||--o{ sys_dict_data : "type_id"
  sys_user ||--o{ sys_user_role : "user_id"
  sys_role ||--o{ sys_user_role : "role_id"
  sys_role ||--o{ sys_role_permission : "role_id"
  sys_permission ||--o{ sys_role_permission : "permission_id"
  sys_permission ||--o{ sys_permission : "parent_id"
  sys_role ||--o{ sys_role_dept : "role_id"
  sys_dept ||--o{ sys_role_dept : "dept_id"
  sys_user ||--o{ sys_login_log : "user_id"
  sys_user ||--o{ sys_user_session : "user_id"
  order_po_header ||--o{ order_po_revision : "header_id"
  order_po_revision ||--o{ order_po_line : "revision_id"
  order_exp_header ||--o{ order_exp_revision : "header_id"
  order_exp_revision ||--o{ order_exp_line : "revision_id"
  order_po_header ||--o| workflow_instance : "business_id（逻辑）"
  order_exp_header ||--o| workflow_instance : "business_id（逻辑）"
  workflow_instance ||--o{ workflow_node_instance : "instance_id"
  workflow_node_instance ||--o{ workflow_task : "node_instance_id"
  workflow_task ||--o{ workflow_action : "task_id"
  workflow_definition ||--o{ workflow_version : "flow_id"
  workflow_version ||--o{ workflow_version_node : "flow_version_id"
  workflow_version ||--o{ workflow_transition : "flow_version_id"
  workflow_version_node ||--o{ workflow_transition : "from_node_id"
```

### 1.3 迁移索引

| 版本 | 内容 |
|---|---|
| V1 | 用户、角色、权限、审计初始表 |
| V2 | 部门、审批单、审批步骤 |
| V3 | 统一审计字段与 UUID、流程定义层 5 张表 |
| V4 | 单据修订与明细，单据头瘦身 |
| V5 | 删除 V3 遗留的 `applicant_id` |
| V6 | 运行层：实例、节点实例、任务、操作流水；删除旧审批步骤 |
| V7 | 命名统一：`sys_dept`、关联表复数、`fk_` 前缀 |
| V8 | 表名复用 OFBiz 实体名 |
| V9 | 列名对齐：`order_no`、`order_type`、`change_id`、权限码 `order:*` |
| V10 | 明细 `line_type` → `item_type` |
| V11 | 历史单号前缀统一为 `SO` |
| V12 | 内置流程模板与种子数据 |
| V13 | `work_effort_node.node_order` |
| V14 | 关联表回退单数、索引前缀统一 `ix_` / `uq_` |
| V15 | 列名收口（`description`、`"order"`、`order_type`）、外键与检查约束改名、状态列注释 |
| V16 | 参考数据层 4 张表（供应商/发票/预算/制度）、`order_header_change.vendor_id` |
| V17 | 单据业务字段：通用 T1（预算/成本中心/项目号/付款方式/税额拆分/紧急程度/附件数/关联单号）+ 类型专属 T2（采购：供应商快照/采购方式/到货日/合同号/账期；报销：费用类别/费用日/收款信息/借款冲销），明细补单位/规格/类目/税率/折扣/物料编码/资产标记/费用日期 |
| V18 | 自然键唯一索引（数据库层防重复）：`work_effort_node (instance_id, node_code, round_no)`、`workflow_transition (from_node_id, to_node_id, condition_type)`、`workflow_participant (node_definition_id, rule_type, coalesce(source_id, 0))`，均带 `where is_deleted = false`；附历史重复回填 |
| V19 | 节点库：新增 `workflow_node`、`workflow_node_participant`；`workflow_activity` 增加 `node_id`；`node_type` 检查放宽以允许 `NODE` |
| V20 | 节点管理权限码：`workflow:node:list/create/update/delete`，仅绑定 `ADMIN` |
| V21 | 办理人规则增加 `ROLE`；删除活动级审批人规则表 `workflow_participant` |
| V22 | 组织种子：`sys_dept.parent_id` 两级结构、`MANAGER`/`FINANCE`/`STAFF` 角色、`USER` 并入 `STAFF`、6 个内置部门 |
| V23 | 重建两条内置流程：改为引用节点库（`SUBMIT → 部门主管 → 财务审批 → END`），并清空在途实例与旧定义 |
| V24 | 审计能力补全：`category`/`module`/`action`/`request_method`/`request_uri`/`http_status`/`duration_ms`/`error_*`/`trace_id`/`extra`，审计只追加 |
| V25 | system 字段补全：用户工号/头像/最后登录 IP/密码修改时间/备注、角色与部门启停、权限模块排序、关联表授权时间 |
| V26 | 系统基础数据：字典类型/字典数据/参数/岗位/用户-岗位 5 张表与 12 个权限码 |
| V24 | 审计能力补全：`category`、模块/动作、请求与链路字段、`extra`、审计查询权限，审计只追加 |
| V25 | system 字段补全：用户工号/头像/登录 IP/密码更新时间/描述、角色与部门启停、权限分组与排序、关联表授予信息 |
| V26 | system 基础表：数据字典、参数配置、岗位、用户-岗位；新增字典/参数/岗位 12 个权限码 |
| V27 | 资源树字段、角色排序/内置/数据范围、部门多级、强制改密、邮箱/手机唯一、`sys_role_dept` |
| V28 | 账号安全：登录日志、密码历史、会话元数据（MFA 恢复码表已随 V30 移除） |
| V29 | 资源树种子（DIR/MENU）、4 个权限码改名、10 个管理类权限码与角色授权回填 |
| V30 | 范围调整：移除 MFA（TOTP）相关表、列与 `system:user:reset-mfa` 权限码 |
| V29（规划） | 资源树种子、权限码统一命名（4 个改名）、新增 10 个管理码、角色授权回填 |

## 2 约定

### 2.1 命名

| 对象 | 约定 | 示例 |
|---|---|---|
| 表 | 单数；单据 `order_<docType>_<part>`、流程 `workflow_*`、主数据 `md_*`、Agent `agent_*`、系统 `sys_*` | `order_po_header` |
| 主键 | `id`，`BIGINT` 自增 | `id` |
| 全局标识 | `uuid` | `uuid` |
| 外键列 | `<entity>_id` | `header_id`、`revision_id`、`assignee_user_id` |
| 业务编码 | `code` | `sys_role.code` |
| 业务单号 | `order_no` | `order_po_header.order_no` |
| 版本/轮次 | `version_no`、`round_no`、`attempt_no` | `workflow_version.version_no` |
| 展示排序 | `"order"`（保留字，SQL 中加引号） | `sys_dept."order"` |
| 启停 | `smallint status`，0 启用 / 1 停用 | `workflow_definition.status` |
| 运行状态 | 字符串 `status` 或 `state` | `workflow_instance.current_state` |
| 备注 | `description` | `sys_dept.description` |
| 审计时间 | `created_time`、`updated_time`、`deleted_time` | — |
| 运行时间 | `_at` | `started_at`、`finished_at` |
| 唯一 | `uq_<table>_<fields>` | `uq_order_po_header_no` |
| 索引 | `ix_<table>_<fields>` | `ix_workflow_instance_state_created` |
| 外键 | `fk_<table>_<field>` | `fk_order_po_header_applicant_id` |
| 检查 | `ck_<table>_<field>` | `ck_workflow_version_status` |

> 例外：V25/V26 落地的 system 表（`sys_permission`、`sys_post`、`sys_dict_data`）使用 `sort`，不再改为 `"order"`；后续新增的 system 表沿用 `sort`，业务/流程表继续用 `"order"`。

### 2.2 通用字段

身份与权限层的纯关联表（`sys_user_role`、`sys_user_post`、`sys_role_permission`、`sys_role_dept`）只保留主键与授予信息；日志/会话表（`sys_login_log`、`sys_user_session`）按各自小节的最小列设计，不做软删除（`sys_user_session` 保留 `uuid` 作为对外 ID）。除此之外的主表都包含：

| 字段 | 类型 | 约束 | 含义 |
|---|---|---|---|
| `id` | `bigint` | 主键，自增 | 代理主键 |
| `uuid` | `varchar(36)` | 非空，唯一 | 全局标识 |
| `created_time` | `timestamptz` | 非空，默认 `now()` | 创建时间 |
| `updated_time` | `timestamptz` | 非空，默认 `now()` | 更新时间 |
| `deleted_time` | `timestamptz` | 可空 | 软删除时间 |
| `is_deleted` | `boolean` | 非空，默认 `false` | 软删除标记 |
| `created_id` | `bigint` | 可空 | 创建人，逻辑指向 `sys_user.id` |
| `updated_id` | `bigint` | 可空 | 更新人 |
| `deleted_id` | `bigint` | 可空 | 删除人 |

软删除由三字段共同表达：`is_deleted = true` + `deleted_time` + `deleted_id`。查询统一带 `is_deleted = false`，没有全局拦截器。只追加的日志/历史表不提供软删除，数据库侧对应用账号撤销 `UPDATE/DELETE`。

### 2.3 类型

| 逻辑类型 | PostgreSQL | 测试库 H2 |
|---|---|---|
| 主键/外键 | `BIGINT GENERATED BY DEFAULT AS IDENTITY` | 同 |
| 短字符串 | `VARCHAR(n)` | 同 |
| 长文本 | `TEXT` | 同 |
| 金额 | `NUMERIC(18,2)` | 同 |
| 数量/单价 | `NUMERIC(18,4)` / `NUMERIC(18,2)` | 同 |
| 布尔 | `BOOLEAN` | 同 |
| 时间 | `TIMESTAMPTZ` | `TIMESTAMP WITH TIME ZONE` |
| 日期 | `DATE` | 同 |
| JSON | `JSONB` | `JSON` |

金额用 `BigDecimal`，禁止 `float` / `double`。JSON 列由 `JsonbStringTypeHandler` 读写，写入使用 `Types.OTHER`。

## 3 表字典

### 3.1 身份、权限与系统基础

#### `sys_user`

登录凭证与人员主数据。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `username` | `varchar(64)` | 否 | 登录名，软删除范围内唯一 |
| `employee_no` | `varchar(64)` | 是 | 工号，未删除范围内唯一（V25） |
| `password` | `varchar(100)` | 否 | BCrypt 哈希（strength 12） |
| `nickname` | `varchar(64)` | 是 | 展示名 |
| `avatar` | `varchar(512)` | 是 | 头像 URL（V25） |
| `email` | `varchar(128)` | 是 | 未删除范围内唯一（V27） |
| `phone` | `varchar(32)` | 是 | 未删除范围内唯一（V27） |
| `dept_id` | `bigint` | 是 | → `sys_dept.id` |
| `status` | `smallint` | 否 | 0 正常 / 1 停用，CHECK（V27） |
| `failed_attempts` | `smallint` | 否 | 连续登录失败次数 |
| `locked_until` | `timestamptz` | 是 | 锁定截止时间 |
| `last_login_at` | `timestamptz` | 是 | 最近登录时间 |
| `last_login_ip` | `varchar(64)` | 是 | 最近登录 IP（V25） |
| `password_updated_time` | `timestamptz` | 是 | 密码最后修改时间（V25） |
| `description` | `varchar(255)` | 是 | 备注（V25） |
| `must_change_password` | `boolean` | 否 | 管理员重置后强制改密，默认 `false`（V27；功能已移出范围，列保留） |

- 唯一：`uq_sys_user_uuid`、`uq_sys_user_username`（部分索引 `where is_deleted = false`）、
  `uq_sys_user_employee_no`、`uq_sys_user_email (lower(email))`、`uq_sys_user_phone`（均带 `is_deleted = false` 与非空条件）
- 索引：`ix_sys_user_dept (dept_id) where is_deleted = false`
- 外键：`fk_sys_user_dept_id → sys_dept.id`
- 检查：`ck_sys_user_status (status in (0, 1))`（V27）
- 说明：邮箱/手机唯一索引在 V27 前必须先做重复检查；历史重复数据人工合并后再迁移。

#### `sys_role`

授权组，权限通过 `sys_role_permission` 关联，数据范围通过 `sys_role_dept` 关联。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `code` | `varchar(64)` | 否 | 角色标识，如 `ADMIN` |
| `name` | `varchar(64)` | 否 | 名称 |
| `description` | `varchar(255)` | 是 | 备注 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用，默认 0（V25） |
| `sort` | `int` | 否 | 展示顺序，默认 0（V27） |
| `built_in` | `boolean` | 否 | 内置角色保护，默认 `false`；`ADMIN` 为 `true`（V27） |
| `data_scope` | `varchar(16)` | 否 | `ALL` / `DEPT` / `DEPT_AND_CHILD` / `SELF` / `CUSTOM`，默认 `SELF`（V27） |

- 唯一：`uq_sys_role_uuid`、`uq_sys_role_code`（部分索引）
- 检查：`ck_sys_role_status (status in (0, 1))`（V25）、`ck_sys_role_data_scope`（V27）
- 说明：停用角色立即不参与授权；`built_in = true` 的角色不可删除、不可改 `code`、不可停用，删除前必须没有用户占用。

#### `sys_user_role`

| 字段 | 类型 | 说明 |
|---|---|---|
| `user_id` | `bigint` | → `sys_user.id`，级联删除 |
| `role_id` | `bigint` | → `sys_role.id`，级联删除 |
| `created_time` | `timestamptz` | 授予时间，默认 `now()`（V25） |
| `created_id` | `bigint` | 授予人 → `sys_user.id`，可空（V25） |

- 主键：`(user_id, role_id)`
- 外键：`fk_sys_user_role_user_id`、`fk_sys_user_role_role_id`，均 `ON DELETE CASCADE`；`created_id` 逻辑引用，不建外键

#### `sys_post`

岗位字典，仅组织属性，不参与授权与审批人解析（V26）。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `code` | `varchar(64)` | 否 | 岗位编码，未删除范围内唯一 |
| `name` | `varchar(64)` | 否 | 名称 |
| `sort` | `int` | 否 | 展示顺序，默认 0 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用，默认 0 |
| `description` | `varchar(255)` | 是 | 备注 |

- 唯一：`uq_sys_post_uuid`、`uq_sys_post_code`（部分索引）
- 索引：`ix_sys_post_status_sort (status, sort) where is_deleted = false`
- 检查：`ck_sys_post_status (status in (0, 1))`

#### `sys_user_post`

用户与岗位多对多（V26）。

| 字段 | 类型 | 说明 |
|---|---|---|
| `user_id` | `bigint` | → `sys_user.id`，级联删除 |
| `post_id` | `bigint` | → `sys_post.id`，级联删除 |
| `created_time` | `timestamptz` | 授予时间，默认 `now()` |
| `created_id` | `bigint` | 授予人 → `sys_user.id`，可空 |

- 主键：`(user_id, post_id)`
- 外键：`fk_sys_user_post_user_id`、`fk_sys_user_post_post_id`，均 `ON DELETE CASCADE`；`created_id` 逻辑引用，不建外键

#### `sys_dict_type`

字典类型（V26）。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `dict_type` | `varchar(100)` | 否 | 业务唯一编码 |
| `name` | `varchar(100)` | 否 | 名称 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用 |
| `description` | `varchar(255)` | 是 | 备注 |

- 唯一：`uq_sys_dict_type_uuid`、`uq_sys_dict_type_code (dict_type) where is_deleted = false`
- 检查：`ck_sys_dict_type_status`

#### `sys_dict_data`

字典数据（V26）。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `type_id` | `bigint` | 否 | → `sys_dict_type.id`，级联删除 |
| `label` | `varchar(100)` | 否 | 展示文本 |
| `value` | `varchar(100)` | 否 | 业务值 |
| `sort` | `int` | 否 | 同类型内排序 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用 |
| `description` | `varchar(255)` | 是 | 备注 |

- 唯一：`uq_sys_dict_data_uuid`、`uq_sys_dict_data_value (type_id, value) where is_deleted = false`
- 索引：`ix_sys_dict_data_type_sort (type_id, sort) where is_deleted = false`
- 检查：`ck_sys_dict_data_status`

#### `sys_config`

运行期系统参数（V26）。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `config_key` | `varchar(128)` | 否 | 参数键，全局唯一 |
| `config_value` | `text` | 是 | 参数值 |
| `name` | `varchar(128)` | 否 | 名称 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用 |
| `description` | `varchar(255)` | 是 | 备注 |

- 唯一：`uq_sys_config_uuid`、`uq_sys_config_key (config_key) where is_deleted = false`
- 检查：`ck_sys_config_status`

#### `sys_permission`

资源树：目录 / 菜单 / 按钮 / 接口统一存一张表；V25 先补分组，V27 升级为树。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `parent_id` | `bigint` | 是 | 父资源 → `sys_permission.id`；根为空（V27） |
| `type` | `varchar(32)` | 否 | `DIR` / `MENU` / `BUTTON` / `API`，默认 `API`（V27 约束） |
| `code` | `varchar(128)` | 是 | 权限码；`BUTTON` / `API` 必填，`DIR` / `MENU` 为空（V27） |
| `name` | `varchar(128)` | 否 | 名称 |
| `module` | `varchar(64)` | 是 | 所属模块，如“用户管理”（V25） |
| `description` | `varchar(255)` | 是 | 说明（V25） |
| `route_path` | `varchar(255)` | 是 | 前端路由，`MENU` 必填（V27） |
| `component` | `varchar(255)` | 是 | 前端组件路径（V27） |
| `icon` | `varchar(64)` | 是 | 菜单图标（V27） |
| `sort` | `int` | 否 | 同级展示顺序，默认 0（V25） |
| `visible` | `boolean` | 否 | 菜单是否显示，默认 `true`（V27） |
| `status` | `smallint` | 否 | 0 启用 / 1 停用，默认 0（V27） |

- 唯一：`uq_sys_permission_uuid`、`uq_sys_permission_code`（V27 改为部分索引：`where code is not null and is_deleted = false`）
- 索引：`ix_sys_permission_module (module, sort) where is_deleted = false`（V25）、
  `ix_sys_permission_parent_sort (parent_id, sort) where is_deleted = false`（V27）
- 外键：`fk_sys_permission_parent_id → sys_permission.id`（V27）
- 检查：`ck_sys_permission_type`、`ck_sys_permission_status`、
  `ck_sys_permission_code_scope ((type in ('DIR','MENU') and code is null) or (type in ('BUTTON','API') and code is not null))`（V27）
- 说明：V29 把现有 34 个扁平权限行挂到菜单下，并执行 4 个权限码改名。

#### `sys_role_permission`

| 字段 | 类型 | 说明 |
|---|---|---|
| `role_id` | `bigint` | → `sys_role.id`，级联删除 |
| `permission_id` | `bigint` | → `sys_permission.id`，级联删除 |
| `created_time` | `timestamptz` | 授予时间，默认 `now()`（V25） |
| `created_id` | `bigint` | 授予人 → `sys_user.id`，可空（V25） |

- 主键：`(role_id, permission_id)`
- 外键：`fk_sys_role_permission_role_id`、`fk_sys_role_permission_permission_id`；`created_id` 逻辑引用，不建外键

#### `sys_role_dept`

角色自定义数据范围（`data_scope = CUSTOM`）的部门集合（V27）。

| 字段 | 类型 | 说明 |
|---|---|---|
| `role_id` | `bigint` | → `sys_role.id`，级联删除 |
| `dept_id` | `bigint` | → `sys_dept.id`，级联删除 |
| `created_time` | `timestamptz` | 授予时间，默认 `now()` |
| `created_id` | `bigint` | 授予人 → `sys_user.id`，可空 |

- 主键：`(role_id, dept_id)`
- 索引：`ix_sys_role_dept_dept (dept_id)`
- 外键：`fk_sys_role_dept_role_id`、`fk_sys_role_dept_dept_id`，均 `ON DELETE CASCADE`

#### `sys_audit_log`

认证与业务操作审计，只追加（`approval_app` 无 `UPDATE/DELETE`）。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `category` | `varchar(16)` | 否 | `AUTH`（认证）/ `OPER`（业务操作），默认 `OPER` |
| `event_type` | `varchar(64)` | 否 | 事件类型 |
| `module` | `varchar(64)` | 是 | 模块名 |
| `action` | `varchar(64)` | 是 | 语义化动作 |
| `actor_id` | `bigint` | 是 | 操作人 |
| `actor_name` | `varchar(64)` | 是 | 操作人快照 |
| `target_type` | `varchar(64)` | 是 | 对象类型 |
| `target_id` | `varchar(64)` | 是 | 对象 ID |
| `ip` | `varchar(64)` | 是 | 来源 IP |
| `user_agent` | `varchar(256)` | 是 | UA |
| `result` | `varchar(16)` | 否 | `SUCCESS` / `FAILED` / `SKIPPED` |
| `detail` | `text` | 是 | 补充说明（错误原因、备注） |
| `request_method` | `varchar(8)` | 是 | HTTP 方法 |
| `request_uri` | `varchar(255)` | 是 | 请求路径（不含 query） |
| `http_status` | `int` | 是 | 响应状态码 |
| `duration_ms` | `int` | 是 | 接口耗时 |
| `error_code` | `varchar(32)` | 是 | 业务错误码 |
| `error_msg` | `varchar(512)` | 是 | 脱敏后的错误摘要 |
| `trace_id` | `varchar(64)` | 是 | 与 `X-Request-Id` 一致 |
| `extra` | `jsonb` | 是 | 结构化上下文：`{"before":{...},"after":{...}}` |

- 索引：`ix_sys_audit_log_created_time (created_time desc)`、`ix_sys_audit_log_actor (actor_id)`、
  `ix_sys_audit_log_category_time (category, created_time desc)`、`ix_sys_audit_log_trace (trace_id)`、
  `ix_sys_audit_log_uri (request_uri)`

#### `sys_dept`

部门树：默认两级种子，最多五级；`parent_id` 为空表示根部门（V27 起支持多级）。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `code` | `varchar(64)` | 否 | 部门编码 |
| `name` | `varchar(64)` | 否 | 名称 |
| `manager_id` | `bigint` | 是 | 部门主管 → `sys_user.id` |
| `parent_id` | `bigint` | 是 | 上级部门 → `sys_dept.id`；为空表示根 |
| `ancestors` | `varchar(500)` | 否 | 祖先路径，如 `0,1,2`；根为 `0`（V27） |
| `level` | `smallint` | 否 | 层级，根为 1，最大 5（V27） |
| `phone` | `varchar(32)` | 是 | 部门联系电话（V27） |
| `email` | `varchar(128)` | 是 | 部门邮箱（V27） |
| `status` | `smallint` | 否 | 0 启用 / 1 停用，默认 0（V25） |
| `description` | `varchar(255)` | 是 | 备注 |
| `"order"` | `int` | 否 | 展示顺序，默认 0 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用（V25） |

- 唯一：`uq_sys_dept_uuid`、`uq_sys_dept_code`（部分索引）
- 索引：`ix_sys_dept_parent (parent_id) where is_deleted = false`、`ix_sys_dept_ancestors (ancestors) where is_deleted = false`
- 外键：`fk_sys_dept_manager_id → sys_user.id`、`fk_sys_dept_parent_id → sys_dept.id`
- 检查：`ck_sys_dept_parent_not_self (parent_id <> id)`、`ck_sys_dept_level (level between 1 and 5)`（V27）、`ck_sys_dept_status`（V25）
- 说明：审批人解析只取本部门 `manager_id`，不向上级递归；多级树的环检测由服务层保证，`parent_id` 不得指向自身或子树。

#### `sys_login_log`

登录明细，只追加；与 `sys_audit_log` 分工：前者按账号检索，后者统一追溯（V28）。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `user_id` | `bigint` | 是 | → `sys_user.id`；账号不存在时为空 |
| `username` | `varchar(64)` | 否 | 登录名快照 |
| `ip` | `varchar(64)` | 是 | 来源 IP |
| `user_agent` | `varchar(512)` | 是 | UA |
| `result` | `varchar(16)` | 否 | `SUCCESS` / `FAILURE` |
| `message` | `varchar(255)` | 是 | 失败原因/备注，不写敏感值 |
| `login_time` | `timestamptz` | 否 | 登录时间，默认 `now()` |

- 索引：`ix_sys_login_log_username_time (username, login_time desc)`、
  `ix_sys_login_log_user_time (user_id, login_time desc)`、`ix_sys_login_log_time (login_time)`
- 外键：`fk_sys_login_log_user_id → sys_user.id ON DELETE SET NULL`；账号不存在时 `user_id` 为空
- 检查：`ck_sys_login_log_result (result in ('SUCCESS','FAILURE'))`
- 保留：目标 180 天，由定时任务清理（当前未实现）；`approval_app` 撤销 `UPDATE/DELETE`。


密码历史功能移出范围，V40 迁移删除该表，不再保留字段。

#### `sys_user_session`

在线会话元数据与吊销状态；会话上下文由 Spring Session 持久化（V28）。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `uuid` | `varchar(36)` | 否 | 对外会话 ID，唯一 |
| `session_id_hash` | `varchar(64)` | 否 | 会话 ID 的 SHA-256，不存原始 Cookie 值 |
| `user_id` | `bigint` | 否 | → `sys_user.id`，级联删除 |
| `ip` | `varchar(64)` | 是 | 登录 IP |
| `user_agent` | `varchar(512)` | 是 | UA |
| `login_time` | `timestamptz` | 否 | 登录时间 |
| `last_access_time` | `timestamptz` | 是 | 最近访问时间 |
| `expires_time` | `timestamptz` | 否 | 绝对过期时间 |
| `revoked_time` | `timestamptz` | 是 | 踢线/登出/失效时间 |
| `revoked_by` | `bigint` | 是 | 操作人 → `sys_user.id`；本人登出为空 |

- 唯一：`uq_sys_user_session_uuid`、`uq_sys_user_session_sid (session_id_hash)`
- 索引：`ix_sys_user_session_user (user_id) where revoked_time is null`、`ix_sys_user_session_expires (expires_time)`
- 外键：`fk_sys_user_session_user_id → sys_user.id ON DELETE CASCADE`
- 说明：登录写入；登出/踢线/改密/权限变更写 `revoked_time`；过期行由定时任务清理。

### 3.2 单据（按类型分表）

> V33 起单据按类型拆表：`order_po_*`（采购）、`order_exp_*`（报销），V35 删除旧的 `order_header` / `order_header_change` / `order_item`。公共列见 3.2.1，类型差异见 3.2.2–3.2.3，完整 DDL 见迁移 `V33__split_order_tables.sql`。

#### 3.2.1 公共列

`*_header` 公共列：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` / `uuid` | `bigint` / `varchar(36)` | 主键 / 全局标识 |
| `is_deleted` / `deleted_time` / `deleted_id` | `boolean` / `timestamptz` / `bigint` | 软删除三字段 |
| `created_time` / `updated_time` | `timestamptz` | 创建 / 更新时间 |
| `created_id` / `updated_id` | `bigint` | 创建 / 更新人 |
| `order_no` | `varchar(64)` | 单号，唯一；按类型前缀 `PO-` / `EXP-` |
| `order_type` | `varchar(32)` | 固定 `PURCHASE` / `EXPENSE_REIMBURSEMENT` |
| `document_status` | `varchar(32)` | `DRAFT` / `SUBMITTED` / `RETURNED` / `CLOSED` |
| `status` | `varchar(16)` | `DRAFT` / `PENDING` / `APPROVED` / `REJECTED` / `WITHDRAWN` |
| `revision_no` | `integer` | 当前修订号 |
| `applicant_id` / `applicant_name` | `bigint` / `varchar(64)` | 申请人及快照 |
| `dept_id` / `dept_name` | `bigint` / `varchar(64)` | 部门及快照 |
| `current_revision_id` | `bigint` | 当前修订 → `*_revision.id` |
| `current_step` / `total_steps` | `smallint` | 审批步骤展示缓存 |
| `current_node_code` / `current_approver_id` | `varchar(64)` / `bigint` | 当前节点与审批人缓存 |
| `currency` / `amount_ex_tax` / `tax_amount` / `amount_total` | `varchar(8)` / `numeric(18,2)` | 当前金额汇总（服务端计算） |
| `submitted_at` / `finished_at` / `close_reason` | `timestamptz` / `varchar(64)` | 提交、结束与关闭原因 |

`*_line` 公共列：`id`、`uuid`、审计列、`header_id`、`revision_id`、`seq_no`、`item_type`、`item_name`、`description`、`quantity`、`unit`、`unit_price`、`tax_rate`、`discount_amount`、`amount_ex_tax`、`tax_amount`、`amount`、`business_fields`。

`*_revision` 公共列：`id`、`uuid`、审计列、`header_id`、`revision_no`、`dept_id`、`dept_name`、`title`、`reason`、`invoice_no`、`invoice_date`、`currency`、`amount_ex_tax`、`tax_amount`、`total_amount`、`budget_id`、`cost_center`、`project_code`、`payment_method`、`urgency`、`attachment_count`、`related_order_no`、`business_fields`、`is_synthetic`、`dataset_version`、`submitted_at`。

#### 3.2.2 采购申请 `order_po_*`

| 表 | 专属列 |
|---|---|
| `order_po_revision` | `vendor_id`、`vendor_name`、`purchase_mode`、`expect_arrival_date`、`contract_no`、`payment_terms` |
| `order_po_line` | `spec`、`category_code`、`material_code`、`asset_flag` |

- 唯一：`uq_order_po_header_no (order_no)`、`uq_order_po_revision_no (header_id, revision_no)`、`uq_order_po_line_seq (revision_id, seq_no)`。
- 索引：`ix_order_po_header_applicant`、`ix_order_po_header_status`、`ix_order_po_header_approver`、`ix_order_po_revision_header`、`ix_order_po_revision_vendor`、`ix_order_po_revision_budget`、`ix_order_po_line_revision`。
- 检查：`ck_order_po_header_type`（固定 `PURCHASE`）、金额等式、税率 `[0,1)`、枚举值。

#### 3.2.3 费用报销 `order_exp_*`

| 表 | 专属列 |
|---|---|
| `order_exp_revision` | `expense_category`、`expense_date`、`payee_name`、`payee_account`、`reimbursement_type`、`loan_offset_amount` |
| `order_exp_line` | `expense_date`、`category_code` |

- 唯一、索引、检查与采购同构，前缀改为 `order_exp_`。
- `payee_account` 库内完整、接口返回掩码，不记录日志。

#### 3.2.4 跨类型视图

```sql
create view v_order_document as
select 'PO'::varchar(8) as doc_type, id, uuid, order_no, status, document_status,
       applicant_id, dept_id, amount_total, current_node_code, current_approver_id,
       submitted_at, created_time
from order_po_header where is_deleted = false
union all
select 'EXP'::varchar(8), id, uuid, order_no, status, document_status,
       applicant_id, dept_id, amount_total, current_node_code, current_approver_id,
       submitted_at, created_time
from order_exp_header where is_deleted = false;
```

- 列表、统计走视图；详情与写操作按 `docType` 路由到具体表。
- 流程运行态通过 `workflow_instance.business_type + business_id` 关联，不建外键。
### 3.3 流程定义（V36 改名）

> 表名已切换：`workflow_definition → workflow_definition`、`workflow_version → workflow_version`、`workflow_version_node → workflow_version_node`、`workflow_node_template → workflow_node_template_template`、`workflow_node_template_rule → workflow_node_template_rule`。下列字段沿用原结构。

#### `workflow_definition`

流程主定义，按单据类型唯一启用。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `code` | `varchar(64)` | 否 | 流程编码，如 `PURCHASE_DEFAULT` |
| `name` | `varchar(128)` | 否 | 名称 |
| `order_type` | `varchar(32)` | 否 | 适用单据类型 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用 |
| `description` | `text` | 是 | 说明 |

- 唯一：`uq_workflow_definition_uuid`、`uq_workflow_definition_code`
- 索引：`ix_workflow_definition_status (status) where is_deleted = false`
- 外键：`fk_workflow_definition_created_id`、`fk_workflow_definition_updated_id → sys_user.id`
- 检查：`ck_workflow_definition_order_type`

#### `workflow_version`

流程版本，发布后只读。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `flow_id` | `bigint` | 否 | → `workflow_definition.id` |
| `version_no` | `integer` | 否 | 版本号，从 1 开始 |
| `status` | `varchar(32)` | 否 | `DRAFT` / `PUBLISHED` / `DISABLED` |
| `start_node_code` | `varchar(64)` | 否 | 起点节点编码 |
| `definition_snapshot` | `jsonb` | 否 | 发布时的完整定义快照 |
| `published_at` | `timestamptz` | 是 | 发布时间 |

- 唯一：`uq_workflow_version_uuid`、`uq_workflow_version_no (flow_id, version_no)`
- 索引：`ix_workflow_version_status`
- 外键：`fk_workflow_version_flow_id`
- 检查：`ck_workflow_version_status`

#### `workflow_version_node`

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `flow_version_id` | `bigint` | 否 | → `workflow_version.id` |
| `node_id` | `bigint` | 是 | → `workflow_node_template.id`；`node_type = NODE` 时必填，`SUBMIT`/`END` 为空 |
| `node_code` | `varchar(64)` | 否 | 节点编码 |
| `node_type` | `varchar(32)` | 否 | `SUBMIT` / `AGENT` / `MANUAL_APPROVAL` / `END` |
| `name` | `varchar(128)` | 否 | 节点名称 |
| `"order"` | `integer` | 否 | 展示顺序 |
| `config` | `jsonb` | 否 | 节点配置 |

- 唯一：`uq_workflow_version_node_uuid`、`uq_workflow_version_node_code (flow_version_id, node_code)`
- 索引：`ix_workflow_version_node_flow_order (flow_version_id, "order") where is_deleted = false`
- 外键：`fk_workflow_version_node_flow_version_id`
- 检查：`ck_workflow_version_node_node_type`

#### `workflow_transition`

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `flow_version_id` | `bigint` | 否 | → `workflow_version.id` |
| `from_node_id` | `bigint` | 否 | → `workflow_version_node.id` |
| `to_node_id` | `bigint` | 否 | → `workflow_version_node.id` |
| `condition_type` | `varchar(32)` | 否 | 条件类型 |
| `condition_expr` | `jsonb` | 是 | 条件表达式 |
| `priority` | `integer` | 否 | 同起点内的匹配顺序 |
| `extended_config` | `jsonb` | 是 | 扩展配置 |

- 唯一：`uq_workflow_transition_uuid`、`uq_workflow_transition_edge (from_node_id, to_node_id, condition_type) where is_deleted = false`（V18）
- 索引：`ix_workflow_transition_flow_from_priority (flow_version_id, from_node_id, priority) where is_deleted = false`
- 外键：`fk_workflow_transition_flow_version_id`、`fk_workflow_transition_from_node_id`、`fk_workflow_transition_to_node_id`

#### `workflow_participant`（V21 已删除）

> 办理人统一在 `workflow_node_template_rule` 配置；本表已随 V21 删除，以下字段仅作历史记录。

节点审批人规则。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `flow_version_id` | `bigint` | 否 | → `workflow_version.id` |
| `node_definition_id` | `bigint` | 否 | → `workflow_version_node.id` |
| `rule_type` | `varchar(32)` | 否 | `USER` / `ROLE` / `DEPT` / `FALLBACK` |
| `source_id` | `bigint` | 是 | 按 `rule_type` 解释的对象 ID |
| `fallback_config` | `jsonb` | 是 | 兜底配置 |
| `priority` | `integer` | 否 | 规则顺序 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用 |

- 唯一：`uq_workflow_participant_uuid`、`uq_workflow_participant_node_rule_source (node_definition_id, rule_type, coalesce(source_id, 0)) where is_deleted = false`（V18；NULL 来源按 0 归一，否则 PostgreSQL 把多个 NULL 视为互不相等）
- 索引：`ix_workflow_participant_node_priority (node_definition_id, priority) where is_deleted = false`、`ix_workflow_participant_source (rule_type, source_id) where is_deleted = false`
- 外键：`fk_workflow_participant_flow_version_id`、`fk_workflow_participant_node_definition_id`；`source_id` 是多态引用，无外键
- 检查：`ck_workflow_participant_rule_type`

#### `workflow_node_template_template`（V19 新增）

节点库：可跨流程复用的节点定义。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `code` | `varchar(64)` | 否 | 节点编码，全局唯一 |
| `name` | `varchar(128)` | 否 | 节点名称 |
| `executor_type` | `varchar(16)` | 否 | `MANUAL` / `AGENT` |
| `description` | `varchar(255)` | 是 | 说明 |
| `config` | `jsonb` | 否 | 执行者配置；Agent 节点在 `config.agent` 内存 profile、模型、Prompt 版本、工具白名单、预算与 `canApprove` |
| `status` | `smallint` | 否 | 0 启用 / 1 停用 |

- 唯一：`uq_workflow_node_template_uuid`、`uq_workflow_node_template_code (code) where is_deleted = false`
- 索引：`ix_workflow_node_template_executor_status (executor_type, status) where is_deleted = false`
- 检查：`ck_workflow_node_template_executor (executor_type in ('MANUAL','AGENT'))`
- 说明：开始/结束节点不进库，它们是流程标记，不是可复用节点。

#### `workflow_node_template_rule`（V19 新增）

人工节点的办理人配置：选人或选部门。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `node_id` | `bigint` | 否 | → `workflow_node_template.id` |
| `rule_type` | `varchar(16)` | 否 | `USER` / `DEPT` / `ROLE` |
| `source_id` | `bigint` | 是 | `USER → sys_user.id`；`DEPT → sys_dept.id`（为空表示申请人所在部门） |
| `dept_scope` | `varchar(16)` | 否 | `MANAGER` / `ALL`，仅 `DEPT` 有意义 |
| `allow_self_approval` | `boolean` | 否 | 关闭时申请人不生成待办 |
| `priority` | `integer` | 否 | 规则顺序 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用 |

- 唯一：`uq_workflow_node_template_rule_uuid`、`uq_workflow_node_template_rule_rule (node_id, rule_type, coalesce(source_id, 0)) where is_deleted = false`
- 索引：`ix_workflow_node_template_rule_node_priority (node_id, priority) where is_deleted = false`
- 检查：`ck_workflow_node_template_rule_rule_type`、`ck_workflow_node_template_rule_dept_scope`

> `workflow_participant`（活动级审批人规则）已在 **V21 删除**：办理人统一在 `workflow_node_template_rule` 配置。

### 3.4 流程运行（V37 改名 + 解耦）

> 表名与字段已切换：`work_effort → workflow_instance`、`work_effort_node → workflow_node_instance`、`work_effort_party_assignment → workflow_task`、`work_effort_status → workflow_action`；实例改用 `business_type` / `business_id` / `business_version`，不再外键单据表。

#### `workflow_instance`

一次流程运行，一条业务单据最多一个实例。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `flow_version_id` | `bigint` | 是 | → `workflow_version.id` |
| `flow_code` | `varchar(64)` | 否 | 流程编码快照 |
| `flow_version_no` | `integer` | 否 | 版本号快照 |
| `flow_definition_snapshot` | `jsonb` | 否 | 发起时锁定的定义快照 |
| `business_type` | `varchar(32)` | 否 | `PO` / `EXP` |
| `business_id` | `bigint` | 否 | 单据头 ID，逻辑引用，无外键 |
| `business_version` | `bigint` | 否 | 单据修订号 |
| `current_state` | `varchar(32)` | 否 | `PENDING` / `APPROVED` / `REJECTED` / `WITHDRAWN` |
| `current_node_instance_id` | `bigint` | 是 | → `workflow_node_instance.id` |
| `state_version` | `integer` | 否 | 并发控制版本 |
| `current_node_code` | `varchar(64)` | 是 | 当前节点编码（展示缓存） |
| `round_no` | `integer` | 否 | 当前轮次 |
| `deadline_at` | `timestamptz` | 是 | 超时时间 |
| `terminal_reason` | `varchar(64)` | 是 | 终态原因 |
| `variables` | `jsonb` | 否 | 运行变量（条件求值白名单） |
| `started_at` | `timestamptz` | 否 | 开始时间 |
| `closed_at` | `timestamptz` | 是 | 结束时间 |

- 唯一：`uq_workflow_instance_uuid`、`uq_workflow_instance_business (business_type, business_id)`。
- 索引：`ix_workflow_instance_state_created (current_state, created_time)`、`ix_workflow_instance_current_node (current_node_instance_id)`、`ix_workflow_instance_business (business_type, business_id)`。
- 外键：`fk_workflow_instance_flow_version_id`、`fk_workflow_instance_current_node_instance_id`。

#### `workflow_node_instance`

节点实例，按轮次可重复。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `instance_id` | `bigint` | 否 | → `workflow_instance.id` |
| `flow_version_id` | `bigint` | 是 | → `workflow_version.id` |
| `flow_version_no` | `integer` | 否 | 版本号快照 |
| `node_definition_id` | `bigint` | 是 | → `workflow_version_node.id` |
| `node_code` | `varchar(64)` | 否 | 节点编码快照 |
| `node_type` | `varchar(32)` | 否 | 节点类型快照 |
| `node_name` | `varchar(64)` | 否 | 节点名称快照 |
| `node_order` | `integer` | 否 | 节点顺序 |
| `business_version` | `bigint` | 否 | 本次审批的单据修订号 |
| `round_no` | `integer` | 否 | 轮次 |
| `completion_mode` | `varchar(16)` | 否 | 默认 `ANY` |
| `state` | `varchar(32)` | 否 | `WAITING` / `RUNNING` / `COMPLETED` / `FAILED` / `SKIPPED` |
| `started_at` / `finished_at` | `timestamptz` | 是 | 开始 / 结束时间 |
| `result_summary` | `jsonb` | 是 | 节点结果摘要 |

- 唯一：`uq_workflow_node_instance_uuid`、`uq_workflow_node_instance_code_round (instance_id, node_code, round_no) where is_deleted = false`。
- 索引：`ix_workflow_node_instance_round (instance_id, round_no, id)`、`ix_workflow_node_instance_state_created (state, created_time)`。
- 外键：`fk_workflow_node_instance_instance_id`、`fk_workflow_node_instance_flow_version_id`、`fk_workflow_node_instance_node_definition_id`。

#### `workflow_task`

人工待办，一个节点可展开多条人员任务。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `instance_id` | `bigint` | 否 | → `workflow_instance.id` |
| `node_instance_id` | `bigint` | 否 | → `workflow_node_instance.id` |
| `business_version` | `bigint` | 否 | 单据修订号 |
| `decision_id` | `bigint` | 是 | Agent 判定，逻辑引用，无外键 |
| `creation_reason` | `varchar(32)` | 否 | 任务生成原因 |
| `handoff_summary` | `varchar(255)` | 否 | 交接摘要 |
| `summary_source` | `varchar(16)` | 否 | 摘要来源 |
| `summary_version` | `varchar(32)` | 是 | 摘要版本 |
| `round_no` | `integer` | 否 | 轮次 |
| `assignee_user_id` | `bigint` | 否 | → `sys_user.id` |
| `assignee_name` | `varchar(64)` | 否 | 处理人快照 |
| `assignee_snapshot` | `jsonb` | 否 | 处理人完整快照 |
| `status` | `varchar(32)` | 否 | `PENDING` / `DONE` / `CLOSED` |
| `close_reason` | `varchar(32)` | 是 | 关闭原因 |
| `action_version` | `integer` | 否 | 并发控制版本 |
| `due_at` | `timestamptz` | 是 | 到期时间（V37 新增） |
| `completed_at` | `timestamptz` | 是 | 完成时间 |

- 唯一：`uq_workflow_task_uuid`、`uq_workflow_task_assignee (node_instance_id, assignee_user_id)`。
- 索引：`ix_workflow_task_assignee_status (assignee_user_id, status, created_time)`、`ix_workflow_task_instance_round (instance_id, round_no)`、`ix_workflow_task_node_status (node_instance_id, status)`。
- 外键：`fk_workflow_task_instance_id`、`fk_workflow_task_node_instance_id`、`fk_workflow_task_assignee_user_id`。

#### `workflow_action`

操作流水，只追加。

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `instance_id` | `bigint` | 否 | → `workflow_instance.id` |
| `node_instance_id` | `bigint` | 是 | → `workflow_node_instance.id` |
| `task_id` | `bigint` | 是 | → `workflow_task.id` |
| `business_version` | `bigint` | 否 | 单据修订号 |
| `actor_type` | `varchar(16)` | 否 | `USER` / `AGENT` / `SYSTEM` |
| `actor_id` | `varchar(64)` | 是 | 多态主体 ID |
| `operator_user_id` | `bigint` | 是 | 实际操作人 → `sys_user.id` |
| `agent_run_id` | `bigint` | 是 | Agent 运行，逻辑引用，无外键 |
| `draft_ref` | `varchar(64)` | 是 | 草稿引用 |
| `action_type` | `varchar(64)` | 否 | 动作类型，如 `SUBMIT`、`APPROVE` |
| `opinion` | `text` | 是 | 意见 |
| `from_state` / `to_state` | `varchar(32)` | 是 | 动作前后状态 |
| `reason_code` | `varchar(32)` | 是 | 原因码（V37 新增） |
| `idempotency_key` | `varchar(128)` | 否 | 幂等键 |

- 唯一：`uq_workflow_action_uuid`、`uq_workflow_action_idem (idempotency_key)`。
- 索引：`ix_workflow_action_instance_created (instance_id, created_time)`。
- 外键：`fk_workflow_action_instance_id`、`fk_workflow_action_node_instance_id`、`fk_workflow_action_task_id`、`fk_workflow_action_operator_user_id`。

### 3.5 主数据（V38 改名 md_*）

> `approval_ref_* → md_*`，字段不变。

只读参考层，应用不写；数据由导入脚本按快照写入。4 张表均继承公共字段（`id`、`uuid`、`is_deleted`、`created_time`、`updated_time`、`deleted_time`、`created_id`、`updated_id`、`deleted_id`）。

#### `md_vendor`

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `vendor_code` | `varchar(64)` | 否 | 本地供应商编码 |
| `name` | `varchar(255)` | 否 | 供应商名称 |
| `normalized_name` | `varchar(255)` | 否 | 归一化名称，用于匹配 |
| `status` | `smallint` | 否 | 0 启用 / 1 停用 |
| `source_system` | `varchar(64)` | 否 | 来源系统 |
| `source_snapshot` | `varchar(64)` | 否 | 来源快照 |
| `source_record_id` | `varchar(64)` | 否 | 来源记录 ID |
| `source_checksum` | `varchar(128)` | 是 | 来源校验和 |
| `is_synthetic` | `boolean` | 否 | 是否合成数据 |

- 唯一：`uq_md_vendor_uuid`、`uq_md_vendor_source (source_system, source_snapshot, source_record_id)`
- 索引：`ix_md_vendor_normalized_name`、`ix_md_vendor_status`

#### `md_invoice`

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `invoice_no` | `varchar(64)` | 否 | 发票号 |
| `vendor_id` | `bigint` | 否 | → `md_vendor.id` |
| `amount` | `numeric(18,2)` | 否 | 发票金额 |
| `currency` | `varchar(8)` | 否 | 币种，默认 `CNY` |
| `invoice_date` | `date` | 否 | 开票日期 |
| `status` | `varchar(32)` | 否 | 有效 / 作废 / 已通过等 |
| 来源列 | 同上 | — | `source_*`、`is_synthetic` |

- 唯一：`uq_md_invoice_uuid`、`uq_md_invoice_source`
- 索引：`ix_md_invoice_vendor_no (vendor_id, invoice_no)`、`ix_md_invoice_date`
- 外键：`fk_md_invoice_vendor_id → md_vendor.id`

#### `md_budget`

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `dept_id` | `bigint` | 否 | → `sys_dept.id` |
| `period_code` | `varchar(16)` | 否 | 预算期间，如 `2026-Q4` |
| `total_amount` | `numeric(18,2)` | 否 | 预算总额 |
| `used_amount` | `numeric(18,2)` | 否 | 已使用金额 |
| `version_no` | `integer` | 否 | 预算版本 |
| `status` | `smallint` | 否 | 0 生效 / 1 停用 |
| `is_synthetic` | `boolean` | 否 | 是否合成数据 |

- 唯一：`uq_md_budget_uuid`、`uq_md_budget_period (dept_id, period_code, version_no)`
- 索引：`ix_md_budget_dept_period_status`
- 外键：`fk_md_budget_dept_id → sys_dept.id`

#### `md_policy`

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `policy_code` | `varchar(64)` | 否 | 制度编码 |
| `title` | `varchar(255)` | 否 | 制度标题 |
| `version_no` | `integer` | 否 | 版本号 |
| `effective_from` | `date` | 否 | 生效起始日 |
| `effective_to` | `date` | 是 | 生效结束日 |
| `content` | `text` | 否 | 制度正文 |
| `source_name` | `varchar(128)` | 否 | 来源名称 |
| `source_url` | `varchar(512)` | 是 | 公开来源地址 |
| `checksum` | `varchar(128)` | 否 | 内容校验和 |
| `status` | `smallint` | 否 | 0 草稿 / 1 生效 / 2 停用 |

- 唯一：`uq_md_policy_uuid`、`uq_md_policy_code (policy_code, version_no)`
- 索引：`ix_md_policy_code_status`、`ix_md_policy_effective`

### 3.6 Agent 表（V39 改名 agent_*）

> `agent_job → agent_job`、`agent_round → agent_round`；4 张未建表直接按 `agent_decision` / `agent_run` / `agent_call` / `agent_trace_event` 定义。

已建 2 张（V6），用于 Agent 预审作业与节点轮次；4 张判定/运行/账本/审计表仅有设计，未建。

#### `agent_job`（已建）

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `request_id` | `bigint` | 否 | → `单据头 ID（按 business_type 区分）` |
| `instance_id` | `bigint` | 否 | → `workflow_instance.id` |
| `node_instance_id` | `bigint` | 否 | → `workflow_node_instance.id` |
| `request_revision_id` | `bigint` | 否 | 本次作业对应的单据修订 |
| `idempotency_key` | `varchar(128)` | 否 | 提交幂等键，唯一 |
| `status` | `varchar(32)` | 否 | `queued` / `running` / `completed` / `failed` |
| `stage` | `varchar(32)` | 是 | 当前阶段 |
| `attempt_no` | `integer` | 否 | 尝试次数 |
| `error_code` | `varchar(64)` | 是 | 失败原因码 |
| `error_message` | `text` | 是 | 可诊断错误信息 |
| `started_at` / `finished_at` | `timestamptz` | 是 | 作业起止时间 |

#### `agent_round`（已建）

| 字段 | 类型 | 空 | 说明 |
|---|---|---|---|
| `instance_id` | `bigint` | 否 | → `workflow_instance.id` |
| `node_instance_id` | `bigint` | 否 | → `workflow_node_instance.id` |
| `profile_code` | `varchar(32)` | 否 | 节点 profile，默认 `PRE_REVIEW` |
| `job_id` | `bigint` | 否 | → `agent_job.id`，唯一 |
| `round_no` / `attempt_no` | `integer` | 否 | 轮次与尝试次数 |
| `status` | `varchar(32)` | 否 | `QUEUED` / `RUNNING` / `SUCCEEDED` / `DEGRADED` / `FAILED` / `CANCELLED` |
| `started_at` / `finished_at` | `timestamptz` | 是 | 轮次起止时间 |

#### 未建 4 张

`agent_decision`（判定与证据）、`agent_run`（Agent 运行）、`agent_call`（逐调用成本账本）、`agent_trace_event`（Trace 事件）。字段设计见本地参考文档；迁移落地前不得在代码中引用。

## 4 受控冗余

下表列出的列不满足 3NF，保留原因明确；调整前先确认没有依赖历史快照或列表查询性能的代码。

| # | 表 | 列 | 依赖 | 原因 |
|---|---|---|---|---|
| 1 | `order_po_header / order_exp_header` | `applicant_name` | `applicant_id` | 申请人改名不改历史单据 |
| 2 | `order_po_header / order_exp_header` | `dept_name` | `dept_id` | 部门改名/合并不改历史 |
| 3 | `order_po_header / order_exp_header` | `current_revision_id`、`current_step`、`total_steps`、`current_approver_id` | 运行层 | 列表页不 join 运行层 |
| 4 | `order_po_header / order_exp_header` | `status` | `workflow_instance.current_state` | 列表过滤；与运行态双写，见 5.2 |
| 5 | `order_po_revision / order_exp_revision` | `total_amount` | `order_po_line / order_exp_line.amount` | 提交后明细不可改，聚合一次算好 |
| 6 | `order_po_line / order_exp_line` | `amount` | `quantity × unit_price` | 金额按行落库，便于对账 |
| 7 | `workflow_instance` | `flow_code`、`flow_version_no`、`flow_definition_snapshot` | `flow_version_id` | 版本锁定，发布新版本不影响在途单据 |
| 8 | `workflow_instance` | `current_node_code`、`round_no` | 节点实例 | 待办列表直接展示 |
| 9 | `workflow_node_instance` | `flow_version_id`、`flow_version_no`、`change_id` | `instance_id` | 单表过滤，避免两级 join |
| 10 | `workflow_node_instance` | `node_code`、`node_type`、`node_name`、`node_order` | `node_definition_id` | 定义变更不改历史节点 |
| 11 | `workflow_task` | `instance_id`、`change_id`、`round_no` | `node_instance_id` | 待办按实例/修订直接过滤 |
| 12 | `workflow_task` | `assignee_name`、`assignee_snapshot` | `assignee_user_id` | 调岗、改名不改历史任务 |
| 13 | `workflow_action` | `instance_id`、`change_id` | `node_instance_id` / `task_id` | 审计流水按实例检索 |
| 14 | `workflow_version` | `definition_snapshot` | `workflow_version_node` / `workflow_transition` | 发布版本不可变 |
| 15 | `workflow_version` | `start_node_code` | 节点定义 | 发起时少一次查询 |
| 16 | `workflow_node_participant` | `flow_version_id` | `node_definition_id` | 按版本取规则 |
| 17 | `sys_audit_log` | `actor_name` | `actor_id` | 用户删除后审计仍可读 |
| 18 | 全局 | JSON 列 | — | 1NF 例外：不参与查询的扩展字段 |

## 5 已知缺口

### 5.1 `workflow_node_instance` 唯一约束（V18 已补）

V18 之前只有 `uq_workflow_node_instance_uuid`，`(instance_id, node_code, round_no)` 没有唯一约束，重试或并发提交可能产生重复节点实例，`current_node_instance_id` 会指向不确定的一条。

V18 已补 `uq_workflow_node_instance_instance_code_round (instance_id, node_code, round_no) where is_deleted = false`，并回填历史重复（保留 id 最小者、其余软删、实例指针回正）。同一迁移还补了流转与审批人规则两条自然键。

遗留：唯一索引只拦截"第二次写入"；命中冲突时 service 层应查回既有记录并幂等返回，而不是抛 500。该语义尚未落地，另行实施。

### 5.2 审批状态双写

`order_po_header / order_exp_header.status` 与 `workflow_instance.current_state` 由 `finishOrder()` 同时更新，数据库层没有一致性约束。权威值应明确为 `workflow_instance.current_state`，`order_po_header / order_exp_header.status` 只作列表投影；若无法保证，至少加一条定时校验或启动自检。

### 5.3 逻辑引用未落外键

`workflow_task.decision_id`、`workflow_action.agent_run_id` 指向尚未落地的判定/Agent 表（`agent_decision`、`agent_run` 仍未建），当前只做逻辑引用，无外键。

### 5.4 可选引用删除策略不一致

`order_po_header / order_exp_header.current_change_id` 使用默认 `NO ACTION`，与"可选引用用 `SET NULL`"的约定不一致。删除修订前必须先把指针置空，否则会报错。

### 5.5 角色与部门启停（V25 已补，V27 补数据范围）

V25 已给 `sys_role`、`sys_dept` 增加 `status`（0 启用 / 1 停用）与 CHECK，并规定停用角色立即失去授权、停用部门不可再新增用户；停用不是删除，关联数据保留。V27 继续补 `data_scope`、`sort`、`built_in` 与部门 `ancestors`/`level`。

### 5.6 测试库与生产库不完全一致

H2 测试库当前覆盖 31 张表，但不建外键，JSON 用 `json` 而非 `jsonb`，索引与约束只镜像了 V18 的三条自然键唯一索引（审批人规则的 `coalesce` 归一无表达式索引支持，用列组合近似）。V27–V29 落地时同步更新 H2 `schema.sql`，但仍以 PostgreSQL 为准；表达式索引（`lower(email)`）与 CHECK 在 H2 上只保证可执行，不保证同等行为。

### 5.7 `sys_permission` 唯一索引与软删除不一致（V27 修复）

现状 `uq_sys_permission_code` 没有 `where is_deleted = false`，软删除后同 `code` 无法重建。V27 删除旧索引并重建为 `where code is not null and is_deleted = false` 的部分唯一索引。

### 5.8 权限码命名的历史不一致（V29 修复）

`order:*` 与 `system:audit:list` 不符合 `module:resource:action` 的模块命名。V29 统一为 `approval:order:*` 与 `system:auditlog:list`，按 `permission_id` 保持角色绑定，并核对旧码无残留。

## 6 与 OFBiz 的关系

表名最初复用 Apache OFBiz 实体名（`order_*`、`work_effort*`、`workflow_*`），V33–V40 已按模块重构为 `order_<docType>_<part>`、`workflow_*`、`md_*`、`agent_*`。字段按本项目裁剪，不照搬 `workEffortId`、`fromDate`、`*_enum_id` 等。参考实现为 Apache OFBiz `release11.04`，只借鉴实体命名与头体结构，不直接复用其表。
