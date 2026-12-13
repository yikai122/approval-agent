# 企业通用权限基线设计

| 项目 | 内容 |
|---|---|
| 文档 | 企业通用权限基线（仓内规格） |
| 版本 | v0.2 |
| 日期 | 2026-12-13 |
| 状态 | 设计稿；V25–V29 已落地，V30 把 MFA（TOTP）移出范围。数据范围、资源 CRUD、6 个管理页、角色/用户新字段已接入；菜单由 `/api/auth/menus` 过滤侧边栏，前端路由仍为静态注册 |
| 上游 | `docs/db-design.md`（表结构）、`docs/security.md`（认证基线）、`docs/design/org.md`（组织模型） |
| 下游 | Flyway V27–V29、`spring/auth`、`spring/system`、前端菜单与按钮权限 |

> 本文回答“企业通用权限基线包含什么、为什么这样切、分几步落地”。
> **字段级定义以 [db-design.md](../db-design.md) 3.1 为准**；本文不重复抄写全部列，只记录模型、边界与迁移策略。
> V25/V26 已提供工号、头像、启停、权限分组、岗位、字典与参数；本设计在其上补齐**资源树、数据范围、部门多级、账号安全与会话持久化**。

## 1 目标与范围

### 1.1 目标

在现有 `sys_user` / `sys_role` / `sys_permission` / `sys_dept` 等表与 V25/V26 已落地的 system 字段基础上，补齐企业通用权限基线的剩余部分，使系统具备：

1. **组织**：部门树（现有种子两级，模型最多五级）、部门启停（V25 已有）、部门联系方式；审批人解析仍然只看本部门 `manager_id`，不向上递归。
2. **账号**：工号、头像、最近登录 IP、密码更新时间、描述（V25 已有）；补强制改密、邮箱/手机唯一；岗位通过 `sys_user_post` 多对多关联（V26 已有）。
3. **角色**：启停（V25 已有）；补排序、内置标识、数据范围（全部/本部门/本部门及下级/仅本人/自定义）。
4. **资源**：`sys_permission` 从“带分组信息的扁平权限码表”升级为“目录 / 菜单 / 按钮 / 接口”统一资源树；权限码统一命名并保留映射。
5. **数据权限**：角色可限定业务单据的查询范围；审批待办/已办始终按任务归属，不受数据范围影响。
6. **账号安全**：自助改密、最近 5 次密码不可复用、登录日志、会话持久化与踢线（MFA 已移出范围）。
7. **审计**：认证事件与业务操作继续落 `sys_audit_log`；登录明细单独落 `sys_login_log`，便于按账号/时间检索与定期清理。

### 1.2 范围内

- 身份与权限层 14 张表：7 张既有表 + V25/V26 的 `sys_post`、`sys_user_post` + V27 的 `sys_role_dept` + V28 的 `sys_login_log`、`sys_user_mfa_recovery_code`、`sys_password_history`、`sys_user_session`。
- 字段扩展：`sys_user`、`sys_role`、`sys_dept`、`sys_permission`；`sys_user_role` / `sys_role_permission` 的授予信息 V25 已加，不再重复。
- 权限码统一为 `module:resource:action`：`order:*` 改为 `approval:order:*`，`system:audit:list` 改为 `system:auditlog:list`；新增 10 个管理类权限码；资源树种子与角色授权迁移。
- 认证相关行为：自助改密、密码历史、登录日志、会话落库与权限变更踢线。
- 接口与前端约定的增量（见第 8 节）。

### 1.3 范围外

- 多租户（`tenant_id`）、SSO/OAuth/LDAP、API Key、IP 白名单。
- 通知、文件等其它通用中台表。数据字典、参数配置（V26）已存在，仅纳入菜单与授权，不重新设计。
- 岗位参与授权或审批人解析。岗位只是组织属性，审批人仍按 `DEPT` / `ROLE` / `USER` 规则解析。
- 审批流引擎语义变更；本次只扩展“谁有权看/管”，不改“谁审谁”。

### 1.4 现状与目标对比

| 项 | 现状（V1–V26） | 目标（V27–V29） |
|---|---|---|
| 身份与权限表 | 9 张（7 + 岗位 2） | 14 张（+角色部门、登录日志、恢复码、密码历史、会话） |
| 权限模型 | 扁平 `code` + `module`/`sort`，全部 `type = API` | 目录/菜单/按钮/接口资源树 |
| 角色启停 | V25 已有 `status` | 补 `sort`、`built_in`、`data_scope` |
| 数据范围 | 无 | `data_scope` + `sys_role_dept` |
| 部门层级 | 两级，V25 已有启停 | 最多五级，`ancestors` + `level` |
| 岗位 | V26 已有 `sys_post` / `sys_user_post` | 纳入菜单与人员编辑，不参与授权 |
| 密码历史 | 无 | 最近 5 次不可复用 |
| MFA 恢复码 | 已实现表 | V30 移出范围，不实施 |
| 登录日志 | 混在审计表 | 独立 `sys_login_log` |
| 会话 | 单实例内存 | Spring Session + `sys_user_session` 元数据 |

> 说明：`sys_dict_type` / `sys_dict_data` / `sys_config` 是 V26 的系统基础表，不计入“身份与权限 14 张”，但纳入资源树与权限码。

## 2 权限模型

### 2.1 四层结构

```text
组织树 sys_dept
   └── 用户 sys_user ──< sys_user_role >── 角色 sys_role
                                              ├──< sys_role_permission >── 资源 sys_permission
                                              └──< sys_role_dept >── 部门（CUSTOM 数据范围）

资源树 sys_permission
   DIR 目录
     └── MENU 菜单
           ├── BUTTON 按钮（前端动作）
           └── API 接口（后端鉴权）
```

- **用户与角色**多对多；一个用户可挂多个角色，权限取并集。
- **角色与资源**多对多；资源树只负责“有哪些可授权项”，不直接绑定用户。
- **角色与部门**仅 `data_scope = CUSTOM` 时使用，表示该角色可查询的部门集合。
- **组织与审批**：`sys_dept.manager_id` 仍是 `DEPT` 审批人规则的唯一来源；部门层级不参与审批人递归。

### 2.2 授权计算顺序

1. 取用户未删除、`status = 0` 的角色；停用/删除角色立即不参与授权。
2. 取这些角色绑定的、未删除且 `status = 0` 的资源。
3. `BUTTON` / `API` 的 `code` 进入 `permissions` 集合，用于 `@PreAuthorize` 与前端按钮显隐。
4. `MENU` / `DIR` 组成菜单树；用户得到“直接绑定的菜单 + 其祖先目录”，不返回未授权的兄弟节点。
5. `data_scope` 取用户所有有效角色中最宽的一档：`ALL > DEPT_AND_CHILD > DEPT > CUSTOM > SELF`；`CUSTOM` 的部门集合取并集。
6. 登录时把角色、权限码快照进会话；**角色/权限/用户状态/部门主管变更后，必须让受影响用户的会话失效**，下一次请求返回 401，避免旧权限继续生效。

### 2.3 关系图

```mermaid
erDiagram
  sys_dept ||--o{ sys_dept : "parent_id"
  sys_dept ||--o{ sys_user : "dept_id"
  sys_post ||--o{ sys_user_post : "post_id"
  sys_user ||--o{ sys_user_post : "user_id"
  sys_user ||--o{ sys_user_role : "user_id"
  sys_role ||--o{ sys_user_role : "role_id"
  sys_role ||--o{ sys_role_permission : "role_id"
  sys_permission ||--o{ sys_role_permission : "permission_id"
  sys_permission ||--o{ sys_permission : "parent_id"
  sys_role ||--o{ sys_role_dept : "role_id"
  sys_dept ||--o{ sys_role_dept : "dept_id"
  sys_user ||--o{ sys_login_log : "user_id"
  sys_user ||--o{ sys_user_mfa_recovery_code : "user_id"
  sys_user ||--o{ sys_password_history : "user_id"
  sys_user ||--o{ sys_user_session : "user_id"
```

## 3 表改造总览

字段级定义见 [db-design.md](../db-design.md) 3.1；本节只列变更意图与迁移归属。

| 表 | 动作 | 关键变更 | 迁移 |
|---|---|---|---|
| `sys_user` | 扩展 | V25 已有 `employee_no`、`avatar`、`last_login_ip`、`password_updated_time`、`description`；补 `must_change_password`、邮箱/手机唯一、`status` CHECK | V27 |
| `sys_role` | 扩展 | V25 已有 `status`；补 `sort`、`built_in`、`data_scope` 与 CHECK | V27 |
| `sys_dept` | 扩展 | V25 已有 `status`；补 `ancestors`、`level`、`phone`、`email`、层级 CHECK | V27 |
| `sys_permission` | 改造 | V25 已有 `module`、`description`、`sort`；补 `parent_id`、`route_path`、`component`、`icon`、`visible`、`status`，扩展 `type` 为 DIR/MENU/BUTTON/API，`code` 允许为空，唯一索引改部分索引 | V27 |
| `sys_role_dept` | 新增 | `role_id`、`dept_id`、`created_time`、`created_id` | V27 |
| `sys_user_role` | 已扩展 | V25 已有 `created_time`、`created_id` | — |
| `sys_role_permission` | 已扩展 | V25 已有 `created_time`、`created_id` | — |
| `sys_post` / `sys_user_post` | 已建 | V26 已建；`sort`、`created_time`、`created_id` | — |
| `sys_login_log` | 新增 | 登录成功/失败、IP、UA、原因、时间 | V28 |
| `sys_user_mfa_recovery_code` | 已移除 | V30 删除 | — |
| `sys_password_history` | 新增 | `password_hash`、`created_time` | V28 |
| `sys_user_session` | 新增 | `session_id_hash`、`uuid`、IP、UA、登录/过期/踢线时间 | V28 |
| `sys_audit_log` | 不变 | 继续承载认证与业务操作审计 | — |
| `sys_dict_type` / `sys_dict_data` / `sys_config` | 不改 | V26 已建，V29 纳入菜单与权限码 | — |

> 关联表仍不套 `uuid` + 软删除；日志/凭证/会话表按最小列设计，见 `db-design.md` 2.2 的例外说明。

## 4 资源树与权限码

### 4.1 资源类型

| `type` | 含义 | `code` | `route_path` / `component` | 用途 |
|---|---|---|---|---|
| `DIR` | 目录 | 空 | 可为空 | 菜单分组，不直接鉴权 |
| `MENU` | 菜单 | 空 | 必填 | 前端路由与菜单树 |
| `BUTTON` | 按钮 | 必填 | 空 | 前端动作显隐 |
| `API` | 接口 | 必填 | 空 | 后端 `@PreAuthorize` |

约束：

- `BUTTON` / `API` 必须有 `code`；`DIR` / `MENU` 的 `code` 必须为空。
- `code` 统一格式 `module:resource:action`，全小写，冒号分隔；模块固定为 `system` / `approval` / `workflow`。除 V29 的集中迁移外，发布后不再改名。
- `MENU` 的 `route_path` 以 `/` 开头；`component` 是前端组件路径。
- 树最多四层：`DIR → MENU → MENU → BUTTON/API`；`BUTTON/API` 只能作为叶子。
- 删除资源前必须确认没有角色绑定；软删除后唯一索引不占用 `code`。

### 4.2 权限码清单

现有 34 个（V1–V26），V29 已统一命名（4 个改名，其余不变）：

```text
# 改名（旧 → 新）
order:create            → approval:order:create
order:view              → approval:order:view
order:approve           → approval:order:approve
system:audit:list       → system:auditlog:list

# 不变（18 个）
system:user:list        system:user:create      system:user:update      system:user:delete
system:role:list        system:role:create      system:role:update      system:role:delete
system:dept:list        system:dept:create      system:dept:update      system:dept:delete
workflow:list           workflow:update
workflow:node:list      workflow:node:create    workflow:node:update    workflow:node:delete

# V26 已新增（12 个）
system:dict:list        system:dict:create      system:dict:update      system:dict:delete
system:config:list      system:config:create    system:config:update    system:config:delete
system:post:list        system:post:create      system:post:update      system:post:delete
```

新增 10 个（默认仅 ADMIN，后续可按需下放）：

```text
system:permission:list    system:permission:create
system:permission:update  system:permission:delete
system:loginlog:list
system:session:list       system:session:kick
system:user:unlock        system:user:reset-password
```

V31 新增 2 个导出码（仅 ADMIN）：

```text
system:auditlog:export    system:loginlog:export
```

合计 **45 个**（V29 口径 44 个含后来被 V30 删除的 `system:user:reset-mfa`；V30 后 43 个，V31 加 2 个导出码）。

> 权限码改名只改 `sys_permission.code` 文本，`sys_role_permission` 按 `permission_id` 绑定，关系不重建；V29 末尾用旧码 → 新码映射表核对，确保库内与代码中不再出现 4 个旧码。
> `system:user:update` 仍可改用户资料与角色；重置密码、解锁拆成独立权限码，便于职责分离。

### 4.3 菜单树种子（V29）

| 层级 | 资源 | 类型 | 路由/组件 | 绑定权限码 |
|---|---|---|---|---|
| 系统管理 | `system` | DIR | — | — |
| └ 用户管理 | `system:user` | MENU | `/system/users` | `system:user:list` + create/update/delete/unlock/reset-password/reset-mfa |
| └ 角色管理 | `system:role` | MENU | `/system/roles` | `system:role:list` + create/update/delete |
| └ 部门管理 | `system:dept` | MENU | `/system/depts` | `system:dept:list` + create/update/delete |
| └ 岗位管理 | `system:post` | MENU | `/system/posts` | `system:post:*` |
| └ 字典管理 | `system:dict` | MENU | `/system/dicts` | `system:dict:*` |
| └ 参数配置 | `system:config` | MENU | `/system/configs` | `system:config:*` |
| └ 菜单与权限 | `system:permission` | MENU | `/system/permissions` | `system:permission:*` |
| └ 登录日志 | `system:loginlog` | MENU | `/system/login-logs` | `system:loginlog:list` + export |
| └ 在线会话 | `system:session` | MENU | `/system/sessions` | `system:session:list` + kick |
| └ 审计日志 | `system:auditlog` | MENU | `/system/audit-logs` | `system:auditlog:list` + export |
| 审批管理 | `approval` | DIR | — | — |
| └ 我的单据 | `approval:order` | MENU | `/orders` | `approval:order:create` / `approval:order:view` / `approval:order:approve` |
| 流程管理 | `workflow` | DIR | — | — |
| └ 流程模板 | `workflow:template` | MENU | `/workflows` | `workflow:list` / `workflow:update` |
| └ 节点库 | `workflow:node` | MENU | `/workflow-nodes` | `workflow:node:*` |

说明：

- `DIR` / `MENU` 没有 `code`，但仍有 `id`，角色授权时按 `permissionIds` 绑定。
- 现有 34 个扁平权限行在 V29 中挂到对应 `MENU` 下；4 个改名行按 id 原地更新，`sys_role_permission` 绑定关系不变。
- 菜单的 `icon`、`sort`、`visible` 在种子中给出；后续由“菜单与权限”页面维护。

### 4.4 角色授权语义

- 角色绑定 `MENU` 才能在菜单树中出现；绑定 `BUTTON/API` 只影响动作与接口，不自动显示菜单。
- `ADMIN` 绑定全部资源；`built_in = true`，不可删除、不可改 `code`、不可停用、不可清空权限。
- `MANAGER` / `FINANCE` / `STAFF` 只绑定业务菜单与动作；系统管理类资源不下放。
- 授权变更（角色权限、用户角色、角色状态）后，立即踢掉受影响用户的会话。

## 5 数据权限

### 5.1 `data_scope` 取值

| 值 | 含义 | 过滤条件 |
|---|---|---|
| `ALL` | 全部 | 无 |
| `DEPT` | 本部门 | `dept_id = 当前用户.dept_id` |
| `DEPT_AND_CHILD` | 本部门及下级 | `dept_id` 属于当前部门子树（按 `ancestors` 前缀） |
| `SELF` | 仅本人 | 申请人/创建人 = 当前用户 |
| `CUSTOM` | 自定义 | `dept_id in (sys_role_dept 中该角色的部门)` |

- 多角色按“最宽”合并：任一角色 `ALL` 即全部；否则取并集。`CUSTOM` 的部门集合取并集。
- 默认值：`ADMIN = ALL`，`MANAGER = DEPT_AND_CHILD`，`FINANCE = ALL`，`STAFF = SELF`。
- `CUSTOM` 至少配置一个部门；清空后按 `SELF` 处理，避免意外放大。

### 5.2 生效面

| 场景 | 是否套数据范围 | 说明 |
|---|---|---|
| 单据列表/详情 | 是 | “全部单据”查询按范围过滤；详情越权返回 404/403 |
| 我的单据 / 待办 / 已办 | 否 | 已按申请人或任务归属过滤，数据范围不重复裁剪 |
| 审批动作 | 否 | 以任务办理人为准；数据范围不能替代 `assignee` 校验 |
| 用户/角色/部门/岗位/字典/参数管理 | 否 | 由功能权限控制；避免管理员因数据范围看不到自己的组织 |
| 登录日志/在线会话 | 否 | 仅 `system:*` 权限控制 |

> 这条边界必须写进服务层注释，避免后续把“能看”误当成“能审”。

### 5.3 与审批任务的关系

- `work_effort_party_assignment` 的任务归属仍是审批权限的唯一依据；`data_scope` 只影响查询面。
- 待办列表不因 `data_scope = SELF` 而漏掉“我作为审批人”的任务。
- 详情接口的判定顺序：任务参与人/申请人/管理员 → 数据范围 → 否则拒绝。

## 6 账号与认证

### 6.1 用户、角色、部门、岗位启停

- `sys_user.status = 1`：禁止登录；已登录会话在下一次请求失效。
- `sys_role.status = 1`（V25 已有）：角色不参与授权、不可再分配；已挂该角色的用户会话失效。
- `sys_dept.status = 1`（V25 已有）：不可新增用户、不可作为新单据部门；已有用户保留但审批 `DEPT` 规则阻断并记录原因。
- `sys_post.status = 1`（V26 已有）：不可再分配给用户；已关联用户保留，仅影响展示与后续岗位规则。
- `ADMIN` 角色 `built_in = true`，不允许停用或删除；系统至少保留一个可用管理员。

### 6.2 密码

- 自助改密：`PUT /api/auth/password`，必须携带当前密码；新密码走 `CredentialPolicy`。
- 密码历史：`sys_password_history` 保留最近 5 次 BCrypt 哈希，新密码命中历史则拒绝。
- 管理员重置：`PUT /api/system/users/{id}/password` 设置 `must_change_password = true`，并记录历史。
- `must_change_password = true` 时，登录响应返回 `passwordChangeRequired = true`；除改密/登出外，其它接口返回 403，直到改密完成。
- **不做周期性强制过期**：遵循 NIST SP 800-63B，避免弱化密码质量；需要合规时再以配置开启 90 天过期，不默认开启。
- 改密成功后写入 `password_updated_time`，并踢掉该用户其它会话。

### 6.3 MFA（已移出范围）

V30 已删除 TOTP 相关表、列与权限码：本项目定位为审批工作流演示，不做双因素认证。生产化如需 MFA，另行评估 passkey/SSO。

### 6.4 登录日志

- 每次密码登录写 `sys_login_log`：成功/失败、账号、用户 ID（可空）、IP、UA、原因、时间。
- 失败原因只写可读短语（“密码错误”“账号锁定”“验证码错误”），不写密码、token、Cookie。
- 保留 180 天，由定时任务清理；审计表仍保留 `category = AUTH` 的认证事件，二者用途不同：
  - `sys_login_log`：按账号/时间检索登录明细；
  - `sys_audit_log`：统一追溯认证与业务操作。

### 6.5 会话

- 目标：会话上下文由 Spring Session JDBC/Redis 持久化，`sys_user_session` 保存可查询的元数据与吊销状态。
- 空闲 30 分钟、绝对 8 小时、并发最多 2 个，保持现状。
- 登录写 `sys_user_session`；登出/踢线写 `revoked_time`；过滤器在下一次请求校验吊销状态并返回 401。
- 多实例部署不再依赖本地 `SessionRegistry`；单实例也使用同一套表，避免重启后“在线会话”列表失真。
- 踢线、改密、角色/权限/状态变更都必须写 `sys_user_session.revoked_time` 并清理 Spring Session。

## 7 迁移计划

> 规则：V1–V26 只增不改；每个迁移可重复执行的部分使用 `if not exists` / `where not exists`；迁移前先跑数据检查。
> V25/V26 已在工作区落地；以下只规划剩余部分。

### 7.1 V27：角色、部门、资源树与强制改密

1. `sys_user` 加 `must_change_password boolean not null default false`；
   - 邮箱/手机部分唯一索引：`lower(email)`、`phone`（均带 `is_deleted = false` 与非空条件）；
   - 补 `ck_sys_user_status`。
2. `sys_role` 加 `sort int not null default 0`、`built_in boolean not null default false`、`data_scope varchar(16) not null default 'SELF'` 与 CHECK；回填：
   - `ADMIN`：`built_in = true`、`data_scope = ALL`；
   - `MANAGER`：`DEPT_AND_CHILD`；
   - `FINANCE`：`ALL`；
   - `STAFF`：`SELF`。
3. `sys_dept` 加 `ancestors varchar(500) not null default '0'`、`level smallint not null default 1`、`phone`、`email` 与 CHECK；按现有 `parent_id` 回填路径与层级。
4. `sys_permission` 加 `parent_id`、`route_path`、`component`、`icon`、`visible`、`status`；
   - 扩展 `type` 约束为 `DIR` / `MENU` / `BUTTON` / `API`；
   - `code` 改为可空；
   - 删除旧 `uq_sys_permission_code`，重建为 `where code is not null and is_deleted = false` 的部分唯一索引；
   - 现有行 `type = API`，父节点在 V29 回填；`sort` 复用 V25 列，不新增 `"order"`。
5. 新建 `sys_role_dept`，带 `created_time`、`created_id`。

### 7.2 V28：安全与可观测表

1. `sys_login_log`、`sys_password_history`、`sys_user_session` 三张表。
2. 对 `sys_login_log`、`sys_password_history` 撤销 `approval_app` 的 UPDATE/DELETE（只追加）。
3. 索引：登录日志按账号/时间、会话按用户/过期时间、恢复码按用户未使用。

### 7.3 V29：资源树种子与授权回填

1. 插入 `DIR` / `MENU` 节点（`code` 为空）。
2. 把现有 34 个权限行挂到对应菜单，设置 `type`（列表类 `API`，增删改类 `BUTTON`）与 `sort`。
3. 执行 4 个旧码改名（`order:*` → `approval:order:*`，`system:audit:list` → `system:auditlog:list`）；按 `permission_id` 保持角色绑定，末尾核对旧码无残留。
4. 插入 10 个新权限码，绑定 `ADMIN`。
5. 按 4.3 给 `MANAGER` / `FINANCE` / `STAFF` 绑定业务菜单与动作。
6. 校验：`code` 共 45 个且无重复、每个 `BUTTON/API` 有父菜单、`ADMIN` 拥有全部资源。

### 7.4 迁移前检查

```sql
-- 邮箱重复（有结果则先人工合并，否则唯一索引会失败）
select lower(email) as email, count(*)
from sys_user
where email is not null and is_deleted = false
group by lower(email)
having count(*) > 1;

-- 手机重复
select phone, count(*)
from sys_user
where phone is not null and is_deleted = false
group by phone
having count(*) > 1;
```

### 7.5 回滚

- 新增列/表可保留，不做自动回滚；应用回退到旧版本时忽略新列/新表。
- 权限树种子一旦被业务使用，不建议回滚；如需撤销，先解绑角色再软删资源。

## 8 接口与代码影响

### 8.1 新增/调整接口

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/api/auth/menus` | 登录 | 当前用户菜单树（`DIR` / `MENU`） |
| PUT | `/api/auth/password` | 登录 | 自助改密（当前密码 + 新密码） |
| POST | `/api/auth/login/recovery` | 公开 | 用恢复码完成 MFA 登录 |
| POST | `/api/auth/mfa/recovery-codes` | 登录 | 重新生成恢复码（密码 + TOTP） |
| GET | `/api/system/permissions/tree` | `system:permission:list` | 资源树 |
| POST/PUT/DELETE | `/api/system/permissions...` | `system:permission:*` | 菜单与权限维护 |
| GET | `/api/system/login-logs` | `system:loginlog:list` | 登录日志分页 |
| GET | `/api/system/sessions` | `system:session:list` | 全员在线会话 |
| DELETE | `/api/system/sessions/{id}` | `system:session:kick` | 管理员踢线 |
| PUT | `/api/system/users/{id}/unlock` | `system:user:unlock` | 解除锁定 |
| PUT | `/api/system/users/{id}/mfa/reset` | `system:user:reset-mfa` | 重置 MFA |
| GET | `/api/system/depts/tree` | `system:dept:list` | 部门树 |

`POST /api/auth/login` 响应增加两个布尔字段：

```json
{ "mfaRequired": false, "mfaSetupRequired": false, "passwordChangeRequired": false }
```

### 8.2 代码分层

| 位置 | 责任 |
|---|---|
| `spring/auth/service/AuthService` | 登录、登出、当前用户、密码校验编排 |
| `spring/auth/service/MfaService` | 绑定、启用、停用、恢复码、重置 |
| `spring/auth/service/SessionService` | 会话元数据、踢线、权限变更吊销 |
| `spring/auth/service/LoginLogService` | 登录日志写入与清理 |
| `spring/system/service/PermissionService` | 资源树 CRUD、菜单树组装 |
| `spring/system/service/PostService` | 岗位 CRUD、用户岗位绑定（已存在） |
| `spring/system/service/RoleService` | 角色状态、数据范围、授权 |
| `spring/system/datascope/DataScope` | 当前用户数据范围解析与 SQL 条件 |
| `spring/security` | 过滤器、Principal、CSRF、会话装配；不写业务规则 |

- `AuthController` 只做参数校验与响应转换，不再直接注入 `SysUserMapper`。
- `auth` / `security` 依赖 `system.service`，不直接依赖 `system.mapper`。
- 数据范围通过 MyBatis-Plus `DataPermissionInterceptor` 或显式条件实现；两种方式都必须在测试里覆盖 SQL。

### 8.3 前端

- 路由守卫：`GET /api/auth/menus` 动态注册路由；无菜单权限的路由不注册。
- 按钮：`v-permission="'system:user:create'"`，权限码来自 `/api/auth/me`。
- 登录后处理优先级：`mfaSetupRequired` → `mfaRequired` → `passwordChangeRequired` → 正常进入。
- 角色页增加“数据范围”和多选部门；用户页增加工号、岗位多选、状态、解锁、重置 MFA。
- 部门页改为树表；岗位/字典/参数页沿用 V26 的 CRUD；切换状态、拖动层级时调用后端校验。

## 9 验收标准

1. `mvn test` 全绿；`SchemaConformanceTest` 覆盖 14 张身份与权限表，实体字段与迁移列一致。
2. 迁移在空库与现有开发库（V1–V26 数据）上均可一次通过；邮箱/手机重复检查有明确失败提示。
3. 权限码 45 个与本文清单一致；18 个不变、4 个按映射改名、12 个 V26 已新增、10 个 V29 新增、V31 再增 2 个；角色绑定不丢，旧码无残留。
4. 菜单树：`ADMIN` 看到全部；`STAFF` 只看到“我的单据”；未授权菜单不返回。
5. 数据范围：`SELF` 用户查不到他人单据；`DEPT_AND_CHILD` 能查到下级部门；`CUSTOM` 只返回配置部门；待办不受影响。
6. 角色停用后，该角色用户下一次请求 401；重新启用并重新登录后恢复授权。
7. 管理员未绑定 MFA 时登录只能进入绑定页；绑定后恢复码只展示一次，旧码作废。
8. 密码历史：连续改回最近 5 次内的密码被拒绝；管理员重置后首次登录必须改密。
9. 登录日志可按账号/时间/结果查询；日志中不出现密码、token、TOTP 密钥。
10. 会话落库后重启应用，未过期会话仍有效；踢线后下一次请求 401；并发仍限制为 2。
11. `docs/db-design.md`、`docs/design/org.md`、`docs/security.md`、`docs/api.md` 与本文无矛盾。

## 10 待确认

| # | 事项 | 默认方案 | 备选 |
|---|---|---|---|
| 1 | 部门最大层级 | 5 级 | 保持 2 级（只加 `status`） |
| 2 | 菜单维护入口 | 仅 `ADMIN` | 开放给拥有 `system:permission:*` 的角色 |
| 3 | 数据范围是否作用于单据详情 | 是 | 仅列表 |
| 4 | 密码周期过期 | 不做（NIST） | 90 天强制过期 |
| 5 | 会话持久化 | Spring Session JDBC | Redis |
| 6 | 恢复码哈希 | SHA-256（高熵一次性码） | BCrypt |

## 11 风险与兼容

- **权限码是契约**：18 个不变、4 个在 V29 集中改名、12 个 V26 已新增、10 个 V29 新增；前端/后端/测试/文档同步。
- **岗位不授权**：`sys_post` 只用于组织展示与人员主数据，不参与 `@PreAuthorize`，也不作为审批人规则来源；需要按岗位审批时另行设计 `POST` 规则。
- **`sys_permission.code` 可空**：实体与 Mapper 需要允许空值；所有按 code 鉴权的地方只取非空叶子。
- **邮箱/手机唯一**：历史重复数据必须先合并；迁移失败时不要跳过索引，人工处理后再执行。
- **会话吊销**：权限变更与用户状态变更必须在同一事务提交后触发，避免“库里停了、会话还在”。
- **单实例兼容**：未接 Spring Session 前，`sys_user_session` 可先作为审计/列表来源，但不能作为唯一会话存储。
- **前端硬编码菜单**：动态菜单上线前保留现有静态路由；上线后逐步切换，避免一次性改版。
- **H2 测试库**：新增 CHECK、部分索引与表达式索引在 H2 上能力有限；以 PostgreSQL 集成为准，H2 只保证 SQL 可执行。
