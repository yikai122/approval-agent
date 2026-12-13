# 审计设计：借鉴成熟实现的取舍

> 适用范围：本仓库 `spring/` 的审计能力建设。
> 约束来源：`docs/security.md`（审计最小字段、上线检查清单）、`docs/db-design.md`（`sys_audit_log` 表）、AGENTS.md（Flyway 只增不改、验证必须全绿）。
> 状态：阶段 0 与阶段 1 已实施；阶段 2 的 CSV 导出已实施；保留清理的目标方案是定时任务（AUTH 180 / OPER 365），当前未实现，暂用运维重置脚本；外发 SPI 未做。本文保留设计论证与实现差异。
> 权限码说明：本文写于 V24，使用 `system:audit:list`；企业权限基线 V29 起统一为 `system:auditlog:list`，历史表述保留不改。
> 参考方式：与 `docs/design/reference-implementations.md` 同规格——只借设计思路，不复制源码。

---

## 1. 先划清三层，再谈借鉴

审计不是一张表，而是三件不同的事。混在一起是所有审计方案失控的起点。

| 层 | 记什么 | 典型消费者 | 本项目现状 |
|---|---|---|---|
| **L1 认证事件** | 登录成功/失败、登出、踢线 | 安全告警、暴力破解检测、等保 | 手写在 `AuthController`，登录有、登出没有 |
| **L2 操作审计** | 谁、何时、通过哪个接口、对哪个对象、做了什么、成功与否 | 事后追责、合规检查、客服排障 | 手写在 30+ 个 Controller 方法末尾，只记成功 |
| **L3 业务历史** | 单据/流程/任务的状态变迁、字段变更前后值 | 业务回溯、审批链路展示 | **已有独立实现**：`order_header_change`、`work_effort_status`、`work_effort_node` |

**结论一：L3 不往审计表里塞。** 审批系统的业务历史已经由业务表承载，审计表只记"谁通过哪个入口触发了什么动作"并引用业务 id，否则就是两份互相矛盾的真相。

**结论二：L1 与 L2 字段差异大**（L2 有 HTTP 方法、URI、耗时、状态码；L1 没有），但它们共享"谁、何时、结果、IP、UA"。是否分表见 §3.1。

---

## 2. 参考了哪些成熟实现

分两组：**生产系统**看真实规模下的取舍，**Java 生态**看工程手法。共 11 个。

### 2.1 生产系统

| 项目 | 它解决的问题 | 关键设计 | 抄什么 | 不抄什么 |
|---|---|---|---|---|
| **Keycloak** | 身份系统审计 | 两套事件模型：用户事件表（type/error/ip/session/user）与管理员事件表（operationType/resourceType/resourcePath/representation/authDetails）；事件监听 SPI 可多路输出；按 realm 配保留窗口并定时清理 | L1/L2 分模型、失败事件带 `error`、保留期、监听器抽象 | 全量 `representation` JSON（体积大、含 PII） |
| **GitLab** | 大型 SaaS 的审计事件 | `audit_events` 表：`author_id/author_name`（作者已删除仍可读）、`entity_id/entity_type/entity_path`、`event_type`、`details`（jsonb，无固定 schema）、`created_at`；另有**审计事件流式外发**（destination 表存 `config jsonb` + 加密 token，事件带 `X-Gitlab-Event-Streaming-Token` 验签）；查询入口只对管理员/审计员开放 | `entity_type/entity_path`（比裸 id 可读）、作者名冗余、`details` 用 jsonb、外发预留 SPI | 本期做流式外发（无消费方） |
| **Kubernetes** | API Server 审计 | 审计策略 = 规则列表，按序匹配、**第一条命中决定级别**；级别 `None / Metadata / Request / RequestResponse`，按资源分别设级；`omitStages` 跳过阶段 | "级别可配、按资源设级"的成本控制思路 | 阶段（stage）模型，Servlet 没有等价物 |
| **Mattermost** | 自托管协作 | `Audits` 表极简：`create_at / user_id / action / extra_info / ip_address / session_id`；`GET /api/v4/audits` 需 `manage_system` 权限 | 最小字段集、查询需高权限 | 无 entity/target，无法定位被操作对象 |
| **Frappe / ERPNext** | 文档型 ERP | `Version` doctype 每次保存存**字段级 diff**：`{changed:[[field,old,new]], added, removed}`，序列化进 `data`；配套 "Audit Trail" 界面按时间对比最多 5 个修订版 | **diff 的结构**（直接照这个 JSON 形状）、按文档查历史 | 全量存整篇文档（我们有业务表，只需关键字段） |
| **Camunda / Flowable** | 流程引擎历史 | 历史级别 `NONE/ACTIVITY/AUDIT/FULL` 决定记录粒度；`ACT_HI_*` 与运行时表分离 | "级别可配"、历史与运行时分离 | 照搬 `ACT_HI_*`（本项目已有 `work_effort_*`） |
| **OFBiz**（数据模型来源，**反面参考**） | ERP 套件 | 官方议题 [OFBIZ-12391 "Trustworthy OFBiz"](https://issues.apache.org/jira/browse/OFBIZ-12391) 承认：800+ 实体里只有几十个带 `createdByUserLogin/lastModifiedDate`，关键单据可被改动而审计无从追查，正在补审计能力 | 只借数据模型（`WorkEffort`/`OrderHeader` 命名沿用） | **不借**其审计现状——照抄 OFBiz 模型不等于照抄它的短板 |

> OFBiz 这条值得单独说：本项目的表名（`work_effort*`、`order_header`）明显来自 OFBiz 数据模型，但 OFBiz 的审计恰恰是它被诟病的短板。**数据模型可以抄，治理能力不能跟着抄。**

### 2.2 Java / Spring 生态

| 项目 | 关键设计 | 抄什么 | 不抄什么 |
|---|---|---|---|
| **Spring Boot Actuator Audit** | `AuditEventRepository` 接口；有 Spring Security 时自动发布认证成功/失败/拒绝事件；默认 `InMemoryAuditEventRepository`；`/actuator/auditevents` 端点 | **监听 Spring Security 事件**，不在登录接口手写审计 | 内存存储、Actuator 端点（`docs/security.md` 要求生产 `deny all`） |
| **RuoYi** | `@Log(title, businessType, operatorType, excludeParamNames)` + `LogAspect`（`@Before` 记耗时、`@AfterReturning`/`@AfterThrowing` 都落库）+ `AsyncManager` 异步写；`sys_oper_log` 与 `sys_logininfor` 两张表；参数/结果截断、敏感字段排除 | 注解+AOP+耗时、成功失败都记、异步落库、参数脱敏、登录日志分表 | 参数 `toString` 拼串（不可查询）、`businessType` 用 int 枚举 |
| **yudao / ruoyi-vue-pro** | `system_operate_log` 带 `trace_id`、`biz_id`、`type/sub_type`、`success`、`extra`；语义化文案与 `__DIFF` 来自 `mzt-biz-log`；另有独立访问日志；`@Async` 落库 | `trace_id`、`biz_id`、显式 `success`、SpEL 文案 | 引入 `mzt-biz-log` 依赖；全量访问日志 |
| **Hibernate Envers / JaVers** | Envers 每实体生成 `*_AUD` 表；JaVers 用 `jv_snapshot`/`jv_commit` 存 JSON 快照 + 对象 diff + JQL | "变更前后快照"思路 | 引入依赖（与 MyBatis-Plus 不契合；JaVers 新版 Spring 集成要求 Boot 4，Boot 3.5 只能锁 7.9.0） |

### 2.3 决策对照（核心产出）

| 决策点 | 各家做法 | 我们的选择 | 理由 |
|---|---|---|---|
| 记录粒度 | K8s 按资源设级；Keycloak 两类事件 | 注解声明 + `category` | 无 BPMN/无多租户，按接口声明足够 |
| 请求体 | GitLab `details` jsonb；K8s Request 级才记 body | `detail`（text，接口消息）+ `extra`（jsonb，before/after） | 可查询优先于完整，又不动既有列 |
| 变更前后值 | Frappe `changed/added/removed`；yudao `__DIFF` | `extra.before/after`，只挑 5~10 个关键字段 | 全量快照会与 L3 重复 |
| 失败记录 | 全部成熟实现都记 | `result=FAILED` + `error_code/error_msg` | 失败才是排障主线 |
| 目标对象 | GitLab `entity_type/entity_path`；Mattermost 无 | `target_type/target_id`（已有） | 够用，`entity_path` 可后续加 |
| 查询权限 | GitLab 审计员；Mattermost `manage_system` | 新权限 `system:audit:list`，仅 ADMIN | 与现有 RBAC 一致 |
| 外发 | GitLab 流式 + 验签；Keycloak SPI | 预留 `AuditSink` 接口，本期只落库 | 无消费方，先不做 |
| 保留期 | Keycloak 保留窗口；RuoYi 手动清空 | 定时任务，AUTH 180 天 / OPER 365 天 | 只增表必须有出口 |
| 不可篡改 | **以上没有一个在应用层做**（GitLab/K8s 靠外部系统） | `revoke UPDATE/DELETE` + 只暴露 insert | 这条我们比多数参考实现做得更实 |

---

## 3. 目标设计

### 3.1 表：单表 + `category`，不分表

| 方案 | 优点 | 缺点 |
|---|---|---|
| A. 拆 `sys_login_log` + `sys_oper_log`（RuoYi） | 字段精简、保留期可不同、权限可分开 | 现有 30+ 调用点全改、两套查询与页面、与已发布迁移纠缠 |
| **B. 单表 + `category`（推荐）** | 改动小、查询统一、仍可按 category 设不同保留期与权限 | 表略宽、空列多 |

选 B。真正需要拆分的信号是"登录日志量级压过操作日志"或"两类日志保留期差一个数量级"，本项目都不到。

在现有 `sys_audit_log` 上**新增列**（`V24`，只增不改）：

| 列 | 类型 | 说明 |
|---|---|---|
| `category` | `varchar(16) not null default 'OPER'` | `AUTH` / `OPER`，已有数据回填 `OPER` |
| `module` | `varchar(64)` | 模块：用户管理 / 角色管理 / 审批单 |
| `action` | `varchar(64)` | 语义化动作：新增用户 / 提交审批 |
| `request_method` | `varchar(8)` | GET/POST/... |
| `request_uri` | `varchar(255)` | 去掉 query，避免把参数写进 URL |
| `http_status` | `int` | 成功 200；失败由异常映射 |
| `duration_ms` | `int` | 接口耗时 |
| `error_code` | `varchar(32)` | 业务错误码（`4002` 等） |
| `error_msg` | `varchar(512)` | 脱敏后的错误摘要，不存堆栈 |
| `trace_id` | `varchar(64)` | 与 Nginx `$request_id`、应用日志 MDC 对齐 |
| `detail` | `text`（保持） | 自由文本：错误原因、备注；不转类型，兼容既有数据 |
| `extra` | `jsonb` | 结构化上下文：`{"before":{...},"after":{...}}` |

索引：`(category, created_time desc)`、`(trace_id)`、`(request_uri)`；保留既有 `(created_time desc)`、`(actor_id)`。

`result` 沿用 `SUCCESS/FAILED/SKIPPED`，不新增 `success` 布尔列（与 `result` 语义重复）；查"失败"用 `result <> 'SUCCESS'`。

### 3.2 埋点：三个入口，不再允许手写

**入口 1：认证事件（覆盖 L1，保留手工埋点）**

最初计划监听 Spring Security 的 `AuthenticationSuccessEvent` / `AbstractAuthenticationFailureEvent` 自动覆盖 L1。
实施时放弃：本项目登录是两步（密码 → MFA 挑战），认证成功只代表密码通过，直接监听会记出
"LOGIN SUCCESS" 而实际还停在 MFA 挑战，与现有 `LOGIN_MFA_CHALLENGE` 语义冲突。

因此 L1 继续在 `AuthController` / `SessionController` 手工落库，并补齐了登出：

```java
auditService.record("LOGOUT", "SUCCESS", actorId, actorName, "USER", ..., request);
```

代价是新增认证方式仍需手工埋点；收益是事件语义与现有 MFA 流程一致。将来若改成单步认证，再切监听器。

**入口 2：`@Audit` + AOP（覆盖 L2）**

```java
@Audit(category = OPER, module = "用户管理", action = "新增用户",
       targetType = "USER", targetId = "#result")
@PostMapping
public ApiResponse<Long> create(@Valid @RequestBody UserCreateRequest request) { ... }
```

- `@Around`：成功记 `SUCCESS` + 耗时；抛异常记 `FAILED` + `error_code/error_msg` 后**原样重抛**；
- `targetId` 支持 SpEL（`#result` / `#id` / `#request.username`）——RuoYi 最欠缺、`mzt-biz-log` 做得最好的部分；
- 前后值：`AuditContext.putBefore/putAfter` 显式放关键字段投影，落进 `extra`。

**入口 3：兜底（本期不做）**

`GlobalExceptionHandler` 里给未标注接口补记 5xx/403。收益是覆盖漏标，代价是噪声与重复；等有真实漏记案例再加。

### 3.3 事务与异步

| 场景 | 做法 | 原因 |
|---|---|---|
| 业务成功 | 切面在 Controller 层、Service 事务提交后写 | 回滚的业务不会留下"成功" |
| 业务失败 | 切面 catch 到异常后立即写 | 此时事务已回滚，审计写在事务之外，不会被连带回滚 |
| 写入失败 | `WARN` 日志，**永不抛出** | 审计不能拖垮主流程 |

切面挂在 Controller 而非 Service，天然绕开了 `REQUIRES_NEW`：Controller 层没有事务边界。

异步：第一期**同步写**。单条 insert、量级小、链路简单可观测；RuoYi/yudao 上异步是因为它们记全量访问日志。P99 超过 20ms 再切 `@Async` + 有界队列 + 丢弃计数。

### 3.4 脱敏与截断

- 字段名黑名单（递归匹配 key）：`password`、`oldPassword`、`newPassword`、`token`、`secret`、`code`、`cookie`、`authorization`；
- 手机号/邮箱按 `docs/security.md` 脱敏；
- `detail` 2000 字符、`error_msg` 512、`extra` 8KB、`user_agent` 256；
- **绝不落** Cookie、`X-XSRF-TOKEN`、密码哈希。

### 3.5 不可篡改

现有 `SysAuditLog extends BaseEntity`，Mapper 是裸 `BaseMapper`，`approval_app` 有 `UPDATE/DELETE` 权限——代码约定挡不住误删，也挡不住有权限的人。

- `V24`：`revoke update, delete on sys_audit_log from approval_app;`
- 应用层：Mapper 只暴露 `insert` 与查询；审计实体去掉 `@TableLogic`；
- 可选（等保要求时）：`BEFORE UPDATE OR DELETE` 触发器直接 `raise exception`。

哈希链能证明未被改，但会让写入串行化、排障复杂，**本期不做**，在文档里注明是有意取舍。

### 3.6 保留期

`AUTH` 180 天、`OPER` 365 天。目标方案：`@Scheduled` 每天凌晨删一批（单批 5000 条防长事务）；量再大再上分区表。当前未实现，见第 9 节。

### 3.7 查询与权限

- `GET /api/audit/logs`：分页 + `category/actor/eventType/targetId/时间区间/traceId` 过滤；
- 新增权限 `system:audit:list`（`V24` 插入 `sys_permission` 并授予 `ADMIN`），普通用户 403；
- 前端"系统管理 → 审计日志"页：列表 + 筛选 + 详情抽屉（`extra` 按 JSON 格式化展示）；
- 导出 CSV 放二期；
- 查询接口本身不记审计（防自激），记一条访问日志到应用日志即可。

---

## 4. 明确不做什么

| 不做 | 理由 |
|---|---|
| 引入 JaVers / Hibernate Envers | 与 MyBatis-Plus 不契合；JaVers 新版 Spring 集成要求 Boot 4；表膨胀 |
| 引入 `mzt-biz-log` 依赖 | 只有 SpEL 文案 + `__DIFF` 值得抄，自己实现百余行足够 |
| 启用 `/actuator/auditevents` | 与 `docs/security.md` 的"生产只暴露 health、`/actuator/**` deny all"冲突 |
| 记全量访问日志（yudao `ApiAccessLog`） | Nginx access log 已覆盖，DB 再存一份是浪费 |
| 把业务流转历史搬进审计表 | L3 已有独立表，重复即矛盾 |
| 哈希链 / 防篡改证明 | 成本收益不划算，等有明确合规条款再评估 |
| 审计事件流式外发 | 无消费方；预留 `AuditSink` 接口即可 |

---

## 5. 实施记录（已完成阶段 0 + 阶段 1）

### 阶段 0：骨架（已落地）

1. `V24__audit_capability.sql`：加列、`extra` jsonb、索引、`system:audit:list` 权限、`revoke UPDATE/DELETE`；
2. 同步 `spring/src/test/resources/h2/schema.sql` 与 `h2/data.sql`（`SchemaConformanceTest`、`ApiContractTest` 会校验）；
3. `@Audit` 注解 + `AuditAspect` + `AuditContext`；切面挂在 Controller 层，业务事务已结束，成功/失败都不需要 `REQUIRES_NEW`；
4. 替换 30+ 处手写 `auditService.record(...)`；登出补记；登录/MFA 保留手工埋点（见 §3.2）；
5. `TraceIdFilter` 生成/透传 `X-Request-Id`，写入 MDC 与 `trace_id`；
6. 顺带修掉实现过程中暴露的缺陷：`BaseEntity` 的审计字段缺少 `@TableField(fill = ...)`，导致 `created_id/updated_id` 从未被 `MetaObjectHandler` 填充。

### 阶段 1：可查（已落地）

7. `GET /api/audit/logs` + 过滤 + 分页 + `system:audit:list`；
8. 前端"系统管理 → 审计日志"页：筛选、列表、详情抽屉。

### 阶段 2：部分落地

9. 保留清理（目标）：定时任务 AUTH 180 / OPER 365；当前未实现，排障与演示用 `deploy/reset-audit-data.sql` 全量清空重建；
10. 导出 CSV：审计日志与登录日志各一个流式端点，独立权限码，导出动作写审计；
11. `AuditSink` SPI 抽象（DB / 文件 / 未来 SIEM）：未做。

### 验证

```bash
cd spring && mvn test     # 全量用例全绿（AuditTrailTest 16 个）
cd vue && pnpm build
```

---

## 6. 为什么做到"闭环"（求职/评审视角）

评审或面试只会问三件事，正对应三个闭环：

1. **查得到吗？** → 有查询 API + 页面 + 权限，而不是"表里有数据"；
2. **追得动吗？** → 有 `trace_id`、目标对象、变更前后值，而不是"谁改了个 id"；
3. **信得过吗？** → 只追加、不可改、有保留期，而不是"应用账号能 DELETE"。

只做第 1 条，是"加了个日志表"；三条都做，才是"设计过审计"。代价可控：阶段 0 + 阶段 1 合计约 1.5 天，且不引入新依赖。

---

## 7. 与现有文档的差异（已同步）

| 文档 | 原状 | 处理 |
|---|---|---|
| `docs/security.md` §6 | `detail` 写作 `jsonb` | 保持 `detail` 为 text，结构化字段另开 `extra` jsonb（见 §3.1） |
| `docs/security.md` §6 | 要求"登出"落库，实际 `logout()` 无审计 | 已补 |
| `docs/security.md` §9 | "审计日志能查到登录与角色变更" | 已具备查询接口与页面 |
| `docs/db-design.md` §`sys_audit_log` | 字段清单未含新增列 | 已随 `V24` 同步 |
| `docs/api.md` | 未声明审计接口 | 已补 `GET /api/audit/logs` |
