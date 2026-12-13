# audit 模块功能审计报告

| 项目 | 内容 |
|---|---|
| 文档 | audit 模块功能检查清单、实测结论与代码检查问题单 |
| 日期 | 2026-12-13 |
| 范围 | `spring/audit`（`@Audit`/AOP/查询）、`spring/auth` 登录日志与会话审计、`vue` 审计/登录日志页面、Flyway `V24`/`V28`/`V29` |
| 方法 | 开源基准调研 → 当前实现盘点 → 真实接口实测（53 例）→ 静态代码审计 → 数据库直查 |
| 基准 | RuoYi-Vue、RuoYi-Plus、eladmin（功能范围）；Keycloak/GitLab/K8s（审计架构，见 `docs/audit-design.md`） |
| 证据 | `.dshwolf/audit-module/`：`probe.ps1`、`probe-results.tsv`、`probe-summary.txt`、`DbCheck.java`、`DbQuery.java`、`mvn-test.log`、`vue-tsc.log`、`vue-build.log` |

> 说明：§2 台账是 2026-12-13 修复前的“as-found”快照；已修复项、代码位置与回归结果见文末 **§8 修复记录**。

---

## 0. 结论速览

**一句话：audit 的“记录—查询—展示—只追加”主链路是通的；但“追得动、信得过、留得住”三件事只完成了一半——变更前后值全空、来源 IP 可伪造、保留期与导出未落地。**

| 维度 | 结果 |
|---|---|
| 功能范围 | 8 个功能域、**59 个功能点**（P0 22 / P1 25 / P2 12），每点带开源依据 |
| 本系统落地 | ✅ 通过 **26** 项 · 🟡 有缺陷 **18** 项 · ❌ 未实现 **15** 项 |
| P0 完成度 | 22 项中 **17 项通过、5 项带缺陷、0 项未实现**（77.3%） |
| 自动化测试 | `mvn -B test`：**196/196 全绿**（31 个测试类；`AuditTrailTest` 6 个） |
| 真实接口实测 | **53 例：49 通过 / 4 失败（92.5%）**；测试数据活跃行 0 残留 |
| 代码检查 | **23 项：P1 4 · P2 11 · P3 8** |
| 前端 | `vue-tsc --noEmit` exit 0；`vite build` 被沙箱 esbuild `spawn EPERM` 阻断（非代码失败） |

### 0.1 必修 Top 4（按风险排序）

1. **P1-01 审计来源 IP 可伪造**：直接带 `X-Forwarded-For: 203.0.113.9` 新增部门，审计行 `ip=203.0.113.9`（实测），Nginx 的 `$proxy_add_x_forwarded_for` 又保留了客户端值。来源 IP 是审计的“谁”的一部分，可伪造等于证据链可污染。
2. **P1-02 `extra` 变更前后值从未落库**：全表 **369/369 行 `extra` 为 NULL**，`AuditContext.put` 全仓 **0 次调用**；`docs/api.md` 却承诺 `{"before":{...},"after":{...}}`。审计只能回答“谁调了哪个接口”，回答不了“把什么改成了什么”。
3. **P1-03 保留期与清理任务未实现**：设计承诺 AUTH 180 天 / OPER 365 天（`docs/audit-design.md:166`），`docs/security.md:192` 又承诺登录日志保留 180 天；实际全仓无 `@Scheduled`，只增表没有出口。
4. **P1-04 审计/登录日志没有导出**：RuoYi、eladmin 都把“按筛选导出”作为日志模块标准能力；本项目接口与页面都没有，合规取证只能手工查库。

### 0.2 值得肯定的三点

- **写接口覆盖完整**：47 个写映射 = 42 个 `@Audit` + 5 个认证/会话手工埋点，没有发现“写了业务但完全没审计”的入口。
- **只追加边界真实存在**：没有修改/删除接口；`V24`/`V28` 对 `approval_app` 撤销了 `UPDATE/DELETE`；实测 `DELETE/PUT/POST /api/audit/logs` 均未改动数据（只是状态码错误，见 P2-02）。
- **链路可追**：`trace_id` 与响应头 `X-Request-Id` 一致，实测可用 `traceId` 反查业务操作；查询权限 `system:auditlog:list` 对普通用户实测 403。

---

## 1. 功能范围：先对齐成熟开源项目

### 1.1 基准：四家做法与本项目取舍

| 能力 | RuoYi-Vue / RuoYi-Plus | eladmin | 本项目取舍 |
|---|---|---|---|
| 采集方式 | `@Log(title, businessType)` + `LogAspect`；`@Before` 记耗时，`@AfterReturning`/`@AfterThrowing` 落库 | `@Log` + `LogAspect`；`INFO`/`ERROR` 两类，异常单独记 `exception_detail` | `@Audit` + `AuditAspect`，成功/失败都记；认证事件手工埋点 |
| 记录内容 | 模块、业务类型、方法、URL、IP、地点、请求参数、返回结果、状态、错误、耗时 | 用户、IP、浏览器、描述、方法、参数、耗时、异常详情 | 模块/动作/目标/URI/HTTP 状态/耗时/错误码/错误摘要/traceId；**不存请求体与响应体** |
| 登录日志 | 独立 `sys_logininfor`；分页、删除、清空、导出、账户解锁 | 操作日志与异常日志；无独立登录日志 | 独立 `sys_login_log`；只读分页，无导出/解锁/清空 |
| 查询/导出 | 操作日志与登录日志均支持条件查询 + Excel 导出 | 操作日志/异常日志查询、详情、删除、清空、导出 | 查询完整；**无导出**；无删除/清空（有意为之） |
| 保留/归档 | 手动清空；无自动保留期 | 手动清空；无自动保留期 | 设计承诺 180/365 天；**无清理任务** |
| 防篡改 | 应用账号可删可清（反面） | 应用账号可删可清（反面） | 无删除接口 + DB 撤销 `UPDATE/DELETE`（强于参考实现） |
| 异步 | `AsyncManager` 异步落库 | `@Async` 异步落库 | 同步写；设计上以“单条 insert、量级小”为由接受 |

参考入口：

- RuoYi 后台手册（系统日志、导入导出、权限注解）：<https://doc.ruoyi.vip/ruoyi-vue/document/htsc.html>
- RuoYi 操作日志控制器：<https://gitee.com/y_project/RuoYi-Vue/blob/master/ruoyi-admin/src/main/java/com/ruoyi/web/controller/monitor/SysOperlogController.java>
- RuoYi 登录日志控制器（含账户解锁）：<https://gitee.com/y_project/RuoYi-Vue/blob/master/ruoyi-admin/src/main/java/com/ruoyi/web/controller/monitor/SysLogininforController.java>
- RuoYi-Plus 系统监控文档（登录日志查询/清理/解锁/导出）：<https://ruoyi.plus/backend/modules/system/monitor.html>
- eladmin 日志系统：<https://deepwiki.com/elunez/eladmin-web/5.2-logging-system>；项目主页：<https://github.com/elunez/eladmin>

> eladmin 的日志导出曾出现 CSV 注入漏洞（CVE-2025-22978），本项目将来做导出时必须对 `= + - @` 开头的内容做转义，不能只做“能下载”。

### 1.2 八个标准功能域

| 编号 | 功能域 | 一句话定义 | 本报告条目 |
|---|---|---|---|
| D1 | 采集与埋点 | 谁、何时、通过哪个接口、对哪个对象、做了什么、成功与否、耗时多少 | 12 |
| D2 | 认证事件 | 登录成功/失败、登出、踢线、改密等账号安全事件 | 7 |
| D3 | 查询与检索 | 分页、类别/事件/人/目标/结果/时间/traceId 过滤、权限与边界 | 13 |
| D4 | 前端消费 | 审计列表、筛选、详情、登录日志页、导出入口 | 8 |
| D5 | 只追加与合规 | 无修改/删除、DB 权限、结果约束、访问权限、查询留痕 | 6 |
| D6 | 保留与生命周期 | 保留期、清理任务、归档/分区、索引与容量 | 4 |
| D7 | 导出与外发 | 审计导出、登录日志导出、导出动作审计、SIEM/Sink | 4 |
| D8 | 测试与文档 | 单测/集成、真实接口、前端类型/构建、性能、文档一致性 | 5 |
| | **合计** | | **59** |

### 1.3 优先级口径

- **P0（22 项）**：缺了就不能回答“谁干了什么”，或过不了内控/审计的基本追问；也是审计模块可用的底线。
- **P1（25 项）**：主链路可用，但责任链、取证效率或合规承诺存在明显缺口；本迭代应补。
- **P2（12 项）**：平台化/规模化能力，或明确不做的能力（全量请求体、哈希链、SIEM、归档分区）；有明确诉求再做。

---

## 2. 功能检查清单台账（59 项逐条）

> 状态口径：**✅ 通过**（代码 + 实测/单测均支持）· **🟡 有缺陷**（功能在但边界不严或承诺未兑现）· **❌ 未实现**（含明确不做的 P2）。
> 证据列给的是最短定位；实测编号对应 `.dshwolf/audit-module/probe-results.tsv`。

### D1 采集与埋点（12 项）

| 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与修复 |
|---|---|---|---|---|
| A-01 注解式操作埋点 | P0 | ✅ | `@Audit` 42 处；`AuditAspect:44-57`；47/47 写接口有审计 | 无 |
| A-02 成功记录（结果/耗时/HTTP 状态） | P0 | ✅ | 实测 C04b；`AuditAspect:73-74` | 无 |
| A-03 失败记录（业务/系统异常） | P0 | ✅ | 实测 C05b；`AuditAspect:75-83` | 校验失败/403 不经过切面，见 P2-11 |
| A-04 模块/动作语义 | P1 | ✅ | 42 处 `module/action`；C04b 断言通过 | 认证事件无 module/action（合理） |
| A-05 目标对象 type/id | P0 | ✅ | C04b（`DEPARTMENT#id`）、C12c（`SESSION#uuid`）；SpEL `#result/#id` | 无 |
| A-06 变更前后值 `extra` | P1 | ❌ | DB **369/369 行 `extra` 为 NULL**；`AuditContext.put` **0 次调用**；`docs/api.md:368` 有承诺 | 在单据/角色/用户/部门等关键变更处 `putBefore/putAfter`；或删掉文档承诺 |
| A-07 请求参数/响应体 | P2 | ❌ | 设计明确不抄 RuoYi 的参数 `toString`（`docs/audit-design.md:50`） | 合规确有需要时，按字段白名单 + 递归脱敏补 |
| A-08 敏感信息不落库 | P0 | 🟡 | C07、F04：密码未出现在审计/登录日志；但无递归 key 黑名单（因为不存请求体） | `errorMsg`/`detail` 可能带用户输入；补 key 黑名单与手机号/邮箱脱敏 |
| A-09 截断与 JSON 合法性 | P1 | 🟡 | `AuditService:24,55` 按字符截 8000 | 截断可能破坏 jsonb，导致整条 insert 失败（P2-08） |
| A-10 写入失败隔离/可观测 | P1 | 🟡 | `AuditService:64-66` 捕获后仅 `WARN` | 无计数器/告警；审计丢失不可见，补 Micrometer + ERROR 日志 |
| A-11 写接口覆盖 | P0 | ✅ | 47 写映射 = 42 `@Audit` + 5 手工（登录/登出/改密/两处踢线） | 无 |
| A-12 traceId 链路 | P1 | ✅ | 实测 C02、C08b；`TraceIdFilter` 回写响应头 | 客户端可伪造任意 traceId，见 P3-02 |

### D2 认证事件（7 项）

| 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与修复 |
|---|---|---|---|---|
| B-01 登录成功 | P0 | ✅ | C01；`AuthController:124-132` | 无 |
| B-02 登录失败（密码/验证码/锁定） | P0 | 🟡 | C03b；验证码失败单独记 `LOGIN_CAPTCHA` | 锁定/停用/密码错误统一文案，审计无法区分（P2-05） |
| B-03 登出 | P0 | ✅ | G02；`AuthController:188-205` | 无 |
| B-04 踢线/强退 | P0 | ✅ | C12c；`SessionController:58`、`AdminSessionController:55` | 结果值 `REVOKED_ONLY` 未文档化（P2-04） |
| B-05 改密/重置密码 | P1 | 🟡 | C13c；`AuthController:168`、`UserController:72` | `PASSWORD_CHANGED` 被归 `OPER`，不是 `AUTH`（P2-01） |
| B-06 登录日志独立表 | P0 | ✅ | `V28` 建 `sys_login_log`；DB 50 行 | 无 |
| B-07 登录日志查询/原因/解锁 | P1 | 🟡 | F01/F02；`LoginLogController` | 无时间区间、无导出、无登录日志页解锁（P2-03） |

### D3 查询与检索（13 项）

| 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与修复 |
|---|---|---|---|---|
| C-01 分页 | P0 | ✅ | B08/B09/B12；`AuditLogController:26-27,39-40` | 无 |
| C-02 类别过滤 | P0 | 🟡 | B01 新数据正确；DB 旧数据 **OPER LOGIN 126 行**、`PASSWORD_CHANGED` 3 行在 OPER | V24 回填与 `categoryOf` 规则不完整（P2-01） |
| C-03 事件类型过滤 | P0 | ✅ | B02 | 无 |
| C-04 操作人过滤 | P0 | ✅ | B03；`like` 匹配 | `%`/`_` 未转义（P3-01） |
| C-05 目标对象过滤 | P1 | ✅ | B05 | 无 |
| C-06 结果过滤 | P0 | 🟡 | B04 | `REVOKED_ONLY` 在 UI/文档之外；无 DB CHECK（P2-04） |
| C-07 traceId 过滤 | P1 | ✅ | B06 | 无 |
| C-08 时间区间过滤 | P0 | ✅ | B07 | 无 |
| C-09 模块/动作过滤 | P1 | ❌ | `AuditLogController:28-34` 无 module/action 参数 | 补 `module`、`action`（RuoYi 的 title/businessType 对应物） |
| C-10 关键字/全文检索 | P2 | ❌ | 仅字段过滤，无 `q` | 数据量大时再加 PG 全文/trigram，不引 ES |
| C-11 边界与非法参数 | P1 | 🟡 | B08/B09/B12 通过；B11 非法时间 **500** | 全局异常映射补 400（P2-02） |
| C-12 查询权限 | P0 | ✅ | A03/C10/C11；`@PreAuthorize('system:auditlog:list')` | 无 |
| C-13 查询自身留痕 | P2 | ❌ | E01：查询前后 total 不变；设计明确不记（`audit-design.md:174`） | 高敏读取建议至少记应用日志/指标；见 P2-10 |

### D4 前端消费（8 项）

| 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与修复 |
|---|---|---|---|---|
| D-01 审计页面/菜单 | P0 | ✅ | `router/index.ts:170-173`、`MainLayout.vue:67`；权限 `system:auditlog:list` | 无 |
| D-02 列表字段 | P1 | 🟡 | 时间/类别/事件/模块/操作人/目标/结果/耗时/IP 均有 | **无 `userAgent`**：后端视图不含该字段，详情却展示（P2-03） |
| D-03 筛选完整 | P1 | 🟡 | `AuditLogView.vue:20-26` 覆盖 category/eventType/actorName/result/timeRange | `targetType`/`targetId`/`traceId` 接口支持但 UI 未暴露 |
| D-04 详情抽屉 | P1 | 🟡 | `AuditLogView.vue:193-229`；extra 可格式化 | UA 永远 `-`；未展示 `httpStatus` |
| D-05 extra 格式化 | P2 | ✅ | `pretty()` 解析失败回退原文 | 无 |
| D-06 导出入口 | P1 | ❌ | 页面无导出按钮，后端无导出接口 | 与 P1-04 一并补 |
| D-07 登录日志页面 | P1 | ✅ | `router/index.ts:158-161`、`LoginLogView.vue` | 无 |
| D-08 登录日志筛选/时间/解锁/导出 | P1 | 🟡 | `LoginLogView.vue:13-14` 仅 username/result | 补时间区间、分页大小、解锁、导出 |

### D5 只追加与合规（6 项）

| 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与修复 |
|---|---|---|---|---|
| E-01 只追加 API | P0 | ✅ | 无 PUT/DELETE 映射；D01-D03 均未改动数据 | 错误方法应 405 而不是 500（P2-02） |
| E-02 DB 权限撤销 | P0 | 🟡 | `V24:48`、`V28:93` 撤销 `approval_app` 的 UPDATE/DELETE | dev 库 `approval_app` **连 SELECT/INSERT 都没有**，生产授权未验证（见 §3.5） |
| E-03 结果/类别约束 | P2 | ❌ | DB 仅 PK + uuid 唯一；无 `result/category` CHECK | 加 CHECK：`SUCCESS/FAILED/SKIPPED`、`AUTH/OPER` |
| E-04 触发器/哈希链 | P2 | ❌ | 无 trigger、无哈希链；`audit-design.md:162` 明确本期不做 | 有等保条款再评估；先保证 DB 权限 |
| E-05 审计访问权限 | P0 | ✅ | C10/C11 普通用户 403；`system:auditlog:list` / `system:loginlog:list` | 无 |
| E-06 查询自身留痕/告警 | P2 | ❌ | E01 证明查询不自激；也无失败登录突增告警 | 至少给“审计查询”记应用日志/指标；见 P2-10 |

### D6 保留与生命周期（4 项）

| 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与修复 |
|---|---|---|---|---|
| F-01 保留期策略 | P1 | 🟡 | 设计 AUTH 180 天 / OPER 365 天；`security.md:192` 登录日志 180 天 | 只有文档，无实现 |
| F-02 清理任务 | P1 | ❌ | 全仓无 `@Scheduled`/`@EnableScheduling` | 按天分批删 + 归档；单批 5000 防长事务 |
| F-03 归档/分区 | P2 | ❌ | 无分区表、无归档表 | 单表 >500 万行再上分区 |
| F-04 索引与容量 | P2 | ✅ | V24 建 category+time/trace/uri 索引；DB 369 行 | `actor_name like '%x%'` 无索引；大表前加 trigram |

### D7 导出与外发（4 项）

| 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与修复 |
|---|---|---|---|---|
| G-01 审计导出 | P1 | ❌ | `AuditLogController` 无 export；页面无按钮 | 流式 CSV，按当前筛选；权限 `system:auditlog:export` |
| G-02 登录日志导出 | P1 | ❌ | `LoginLogController` 无 export；页面无按钮 | 同上，独立权限 |
| G-03 导出动作审计 | P1 | ❌ | 无 EXPORT 事件 | 每次导出写一条 OPER/EXPORT 审计，含筛选条件与行数 |
| G-04 SIEM/AuditSink | P2 | ❌ | `docs/audit-design.md` 明确本期不做；无 SPI | 预留接口即可，不引依赖 |

### D8 测试与文档（5 项）

| 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与修复 |
|---|---|---|---|---|
| H-01 单元/集成测试 | P1 | ✅ | `mvn -B test` 196/196；`AuditTrailTest` 6 个 | 登录日志/时间过滤/trace/只追加/改密未覆盖（H-01 缺口） |
| H-02 真实接口实测 | P1 | ✅ | 53 例；49 通过 / 4 失败 | 4 失败见 §3.3 |
| H-03 前端类型/构建 | P1 | 🟡 | `vue-tsc` exit 0；`vite build` 沙箱 EPERM | 需在非沙箱环境补跑一次 `pnpm build` |
| H-04 写入性能/异步 | P2 | 🟡 | 同步写；设计接受（`audit-design.md:145`） | 无 P99 证据；量上来再切 `@Async` + 有界队列 |
| H-05 文档一致性 | P2 | 🟡 | 见 §5 | 逐条修文档或代码 |

**统计核对**：D1 12 + D2 7 + D3 13 + D4 8 + D5 6 + D6 4 + D7 4 + D8 5 = **59**；✅ 26 · 🟡 18 · ❌ 15。

---

## 3. 验证任务设计与执行结果

### 3.1 设计思路

清单只回答“该有什么”，能不能用要靠任务验证。按五层设计，全部可重复执行：

| 层 | 任务 | 覆盖目标 |
|---|---|---|
| L1 单元/集成 | `cd spring && mvn -B test` | 业务规则、切面成功/失败、查询权限、Schema/契约 |
| L2 真实接口 | `.dshwolf/audit-module/probe.ps1`（curl + cookie jar，对运行中的 `127.0.0.1:8080`） | 53 例：权限、采集、查询、登录日志、只读边界、清理 |
| L3 前端 | `cd vue && pnpm exec vue-tsc --noEmit`；`pnpm build` | 类型契约、构建可用性 |
| L4 数据层 | `.dshwolf/audit-module/DbCheck.java`（JDBC 直连 dev 库） | 行数、`extra` 空值、category/result 分布、触发器、约束、`approval_app` 权限 |
| L5 代码检查 | 逐文件静态审计 + 调用点扫描 | 覆盖、脱敏、错误映射、文档一致性 |

### 3.2 自动化测试（L1）

- `mvn -B test`（20:30 复跑）：**Tests run: 196, Failures: 0, Errors: 0, Skipped: 0, BUILD SUCCESS**（约 1:22；日志 `.dshwolf/audit-module/mvn-test.log`）。
  - 注：PowerShell 的 `Tee-Object` 会把 JVM 的 `Sharing is only supported...` stderr 警告计为 exit 1；以 Maven 汇总行为准，测试全绿。
- 与 audit 直接相关的用例：`AuditTrailTest`（6 个：成功落库、失败落库、登出、查询权限、事件过滤、密码不落审计）。
- 全绿不等于规则覆盖完整：审计模块仍缺登录日志、时间过滤、traceId、只追加、改密等用例（见 H-01 与 P2-09）。

### 3.3 真实接口实测（L2）

- **53 例：49 通过 / 4 失败（92.5%）**；测试数据活跃行 0 残留（软删用户 2、软删部门 2；审计/登录日志按只追加保留 8 + 6 行，已披露）。
- 覆盖：匿名 401、普通用户 403、admin 查询、登录成功/失败、登出、踢线、改密、部门成功/失败操作、自定义 traceId、分页边界、类别/事件/人/目标/结果/时间/traceId 过滤、登录日志过滤、只读边界、查询不自激。

| 失败用例 | 接口 | 期望 | 实际 | 根因 |
|---|---|---|---|---|
| B11 | `GET /api/audit/logs?startTime=not-a-date` | 400 | **500** | `GlobalExceptionHandler:48-53` 把 `MethodArgumentTypeMismatchException` 落进通用 `Exception`（P2-02） |
| D01 | `DELETE /api/audit/logs` | 405 | **500** | 同上，`HttpRequestMethodNotSupportedException` 被通用处理（P2-02） |
| D02 | `PUT /api/audit/logs` | 405 | **500** | 同上 |
| D03 | `POST /api/audit/logs` | 405 | **500** | 同上 |

> 这 4 例失败不改变“没有删除/修改能力”的结论：请求没有匹配到任何写方法，数据未被改动；问题是错误语义与日志噪声。服务端日志已确认对应异常类型。

### 3.4 前端验证（L3）

- `vue-tsc --noEmit`：**exit 0**（`.dshwolf/audit-module/vue-tsc.log`）。
- `pnpm build` 的 `vite build` 阶段被沙箱阻断：`Error: spawn EPERM`（esbuild 启动子进程需要管道 stdio），属沙箱边界，不是代码失败；需在非沙箱环境补跑一次。
- 静态对照发现：审计页有 5 个筛选控件、覆盖 6/9 个查询参数；`targetType`/`targetId`/`traceId` 未暴露；登录日志页只有 username/result；详情抽屉的 `userAgent` 在后端视图里不存在。

### 3.5 数据层直查（L4）

| 检查项 | 结果（2026-12-13 20:17，dev 库） |
|---|---|
| `sys_audit_log` 总量 | **369 行**（首行 2026-12-12 20:57） |
| `extra` 空值 | **369 / 369（100% NULL）** |
| category 分布 | AUTH 67 / OPER 302 |
| LOGIN 的 category | AUTH 40 / **OPER 126**（V24 前的历史回填） |
| `PASSWORD_CHANGED` | **OPER 3 行** |
| result 分布 | SUCCESS 301 / FAILED 64 / **REVOKED_ONLY 4** |
| `sys_login_log` | 50 行（SUCCESS 25 / FAILURE 25） |
| 触发器 | 无 |
| 约束 | 仅 PK + `uuid` 唯一；无 `result/category` CHECK |
| `approval_app` 权限 | 对 `sys_audit_log`/`sys_login_log` 的 SELECT/INSERT/UPDATE/DELETE **全部为 false**（dev 库未按部署文档授权） |
| 探针残留 | 活跃用户/部门 0；审计 8 行 + 登录日志 6 行按只追加保留 |

> **环境限制**：dev 库应用账号是 `approval_dev`（owner），不是 `approval_app`；因此“撤销 UPDATE/DELETE”在 dev 上无法用 `approval_app` 做正反验证，只能确认 SQL 存在且 `has_table_privilege` 为 false。生产需用 `approval_app` 复核 SELECT/INSERT 仍在、UPDATE/DELETE 已无。

### 3.6 代码检查（L5）

- 写接口覆盖：47/47；`@Audit` 42 + 手工 5。
- `AuditContext.put` 调用：**0**。
- `@Scheduled`/`@EnableScheduling`：**0**。
- 导出方法/权限：**0**。
- 问题单 23 项：P1 4 / P2 11 / P3 8（见 §4）。

---

## 4. 代码检查问题单

### 4.1 统计

| 级别 | 数量 | 含义 |
|---|---|---|
| P1 | 4 | 审计证据链或合规承诺的直接缺口 |
| P2 | 11 | 中等安全/正确性/可用性问题 |
| P3 | 8 | 低危、规范性或体验问题 |
| 合计 | **23** | |

### 4.2 P1（4 项）

| 编号 | 问题 | 关键位置 | 影响 | 修复 |
|---|---|---|---|---|
| P1-01 | 审计来源 IP 可被客户端 `X-Forwarded-For` 伪造 | `application.yml:24`（`forward-headers-strategy: framework`）、`AuditService:75`、`LoginLogService:65`、`deploy/nginx/snippets/approval-proxy.conf:4` | 实测 `ip=203.0.113.9`；Nginx `$proxy_add_x_forwarded_for` 保留客户端值，审计“来源”不可信 | Nginx 改为 `proxy_set_header X-Forwarded-For $remote_addr`（或统一用 `X-Real-IP`）；只信任固定代理；补“伪造 XFF 不得改变审计 IP”的集成测试 |
| P1-02 | `extra` 变更前后值从未写入 | `AuditContext`（0 调用）、`docs/api.md:368` | 369/369 行为 NULL；“金额从 1 万改成 10 万”无法回答，审计只剩接口调用记录 | 在 `OrderDocumentService`/`RoleService`/`UserService`/`DepartmentService` 关键变更处 `AuditContext.put("before", ...)`/`put("after", ...)`；补断言 `extra` 非空的用例 |
| P1-03 | 保留期与清理任务未实现 | 全仓无 `@Scheduled`；`docs/security.md:192` | 只增表无出口；180 天承诺不成立；长期膨胀影响查询与备份 | 新增每日清理任务：AUTH 180 天 / OPER 365 天，单批 5000；清理前归档；清理动作本身写系统日志/指标 |
| P1-04 | 审计与登录日志无导出 | `AuditLogController`、`LoginLogController`、两个 Vue 页面 | 合规取证只能查库；RuoYi/eladmin 的标准能力缺失 | 流式 CSV 导出，按当前筛选；独立权限码；每次导出写 EXPORT 审计；对 `= + - @` 做 CSV 注入转义 |

### 4.3 P2（11 项）

| 编号 | 问题 | 关键位置 | 影响 | 修复 |
|---|---|---|---|---|
| P2-01 | 认证事件 category 不完整：旧 LOGIN 回填 OPER、`PASSWORD_CHANGED` 归 OPER | `AuditService:84-91`、`V24` 回填、DB 实测 | `category=AUTH` 漏掉 126 条历史登录与 3 条改密；按类别取证不完整 | 新迁移按 `event_type` 回填 AUTH；`categoryOf` 加入 `PASSWORD_*`；加 CHECK；文档说明历史边界 |
| P2-02 | 非法参数/不支持方法返回 500 | `GlobalExceptionHandler:48-53` | B11/D01-D03 失败；客户端无法区分“参数错/方法不允许/服务异常”，错误日志被污染 | 增加 `MethodArgumentTypeMismatchException`→400、`HttpRequestMethodNotSupportedException`→405、`NoResourceFoundException`→404 |
| P2-03 | `AuditLogView` 缺 `userAgent`，前端却展示 | `AuditLogView.java:6-27`、`AuditLogView.vue:219`、`types.ts:446` | 详情抽屉 UA 永远 `-`；丢失客户端证据 | 视图补 `userAgent`；补契约测试断言字段存在 |
| P2-04 | `REVOKED_ONLY` 结果值未文档化、无约束 | `AdminSessionController:55`、`docs/db-design.md`（SUCCESS/FAILED/SKIPPED） | 查询/导出/前端无法预期；统计口径分裂 | 改为 `SKIPPED`，或把 `REVOKED_ONLY` 写进文档与 CHECK；前端标签兼容 |
| P2-05 | 登录失败原因不可区分（锁定/停用/密码错） | `AuthController:117-120` | 审计只能看到“密码错误或账号不可用”；无法回答“账号是否被锁” | 捕获 `LockedException`/`DisabledException` 等分别写原因；锁定事件单独记一条 |
| P2-06 | 查询缺 module/action 过滤 | `AuditLogController:28-34` | 无法按“角色管理/修改角色”取证；只能靠事件类型枚举 | 增加 `module`、`action`、`actorId`、`httpStatus` 过滤；前端补下拉/输入 |
| P2-07 | 审计写入失败只 WARN，无指标 | `AuditService:64-66` | 审计静默丢失；合规场景不可接受 | Micrometer counter + ERROR（含 traceId）；可选本地 spool/outbox |
| P2-08 | `extra` 截断可破坏 jsonb | `AuditService:55`、`JsonbStringTypeHandler` | 超长 before/after 被截成非法 JSON，insert 失败，整条审计丢失 | 结构化截断（限制字段数/值长度）或改为 `jsonb` 构造；补超长用例 |
| P2-09 | 审计测试夹具仍用已下线的 `USER` 角色 | `AuditTrailTest:211` | H2 与生产角色模型漂移；测试通过不能证明生产正确 | 夹具改 `STAFF`；补“按生产角色建号”的用例 |
| P2-10 | 审计查询/高敏读取无留痕、无告警 | 设计明确不记（`audit-design.md:174`）；无告警 | 内部人批量查审计不可发现；失败登录暴增无告警 | 查询记应用日志/指标；失败登录/踢线/权限变更做阈值告警 |
| P2-11 | 403/400 不落审计 | `@EnableMethodSecurity` 先于 `AuditAspect`；参数解析先于方法调用 | 越权尝试、参数攻击没有审计记录；与“失败才是排障主线”冲突 | 在 `GlobalExceptionHandler`/安全入口补兜底事件，去重；或明确文档边界 |

### 4.4 P3（8 项）

| 编号 | 问题 | 位置 | 修复 |
|---|---|---|---|
| P3-01 | `like` 查询未转义 `%`/`_` | `AuditQueryService:27-28` | 转义通配符；或改为前缀匹配 + 索引 |
| P3-02 | 信任任意客户端 `X-Request-Id` | `TraceIdFilter:31-37` | 校验格式（UUID/`[A-Za-z0-9-]{1,64}`）；不可信来源生成新值 |
| P3-03 | 登录日志用户名精确匹配、默认 size 10 | `LoginLogService:42`、`LoginLogController:27` | 改 `like`；与审计页统一默认 20；前端补分页大小 |
| P3-04 | `actor_name like '%x%'` 无索引 | `AuditQueryService:28`、V24 索引 | 大表前加 `pg_trgm`/前缀索引；或改精确+下拉 |
| P3-05 | 未知异常只记类名 | `AuditAspect:82` | 记 `getRootCause` 摘要（仍不落堆栈）；与 error_code 映射 |
| P3-06 | 文档写 171 个用例，实际 196 | `AGENTS.md`、`docs/audit-design.md:215` | 改 196；或建立“测试数自动写入”门禁 |
| P3-07 | 登录日志页不展示 userId、无客户端详情 | `LoginLogView.vue` | 补 userId/详情抽屉；至少与审计页一致 |
| P3-08 | `sys_audit_log` 保留 `is_deleted/updated_*` 等可写列 | `SysAuditLog extends BaseEntity`、DB 列 | 只追加表不建议带软删/更新字段；新表/迁移收敛，或明确禁用并加触发器 |

---

## 5. 文档与实现不一致

| # | 文档声称 | 实际 | 处理 |
|---|---|---|---|
| 1 | `docs/api.md:368`：业务操作 `extra` 存 before/after | 369/369 行为 NULL；`AuditContext.put` 0 调用 | 补实现，或删承诺（P1-02） |
| 2 | `docs/security.md:192`：登录日志保留 180 天，由定时任务清理 | 无 `@Scheduled`，无清理任务 | 补任务（P1-03）或改文档 |
| 3 | `docs/db-design.md`/`docs/api.md`：result 为 `SUCCESS/FAILED/SKIPPED` | 实际存在 `REVOKED_ONLY` | 统一取值并加 CHECK（P2-04） |
| 4 | 前端 `types.ts:446` 有 `userAgent`，详情展示 | 后端 `AuditLogView` 不含该字段 | 后端补字段（P2-03） |
| 5 | `AGENTS.md`/`audit-design.md` 写 171 个用例 | 实测 196 | 改 196（P3-06） |
| 6 | `deploy/README.md`：`approval_app` 有 SELECT/INSERT/UPDATE/DELETE，默认权限自动授予 | dev 库 `approval_app` 对审计/登录日志四项权限全 false | 生产复核授权；本地库按部署脚本补齐（环境问题，见 §3.5） |
| 7 | `docs/audit-design.md` 阶段 2 标注“保留期、导出、外发未做” | 与代码一致 | 保留；但 `security.md` 的保留承诺需同步降级或补实现 |

---

## 6. 修复路线图

| 优先级 | 项 | 预估 | 验证方式 |
|---|---|---|---|
| **立即** | P1-01 来源 IP 可信链（Nginx + Spring + 测试） | 0.5 天 | 带伪造 XFF 的写请求，审计 IP 必须仍是真实来源 |
| **立即** | P1-02 `extra` before/after 埋点（用户/角色/部门/单据各 1 条主路径） | 1–1.5 天 | 新增用例：改角色权限后 `extra.before/after` 非空且字段正确 |
| **立即** | P1-03 保留期 + 每日清理 + 归档 | 1 天 | 造 180/365 天边界数据，跑任务后断言保留窗口 |
| **立即** | P1-04 审计/登录日志 CSV 导出 + 导出审计 + CSV 注入防护 | 1 天 | 按筛选导出，行数一致；导出动作有 EXPORT 审计；`=cmd` 不被执行 |
| 本迭代 | P2-01 category 回填 + `categoryOf` + CHECK | 0.5 天 | `category=AUTH` 能查到 `LOGIN/LOGOUT/PASSWORD_*`；旧数据迁移后计数一致 |
| 本迭代 | P2-02 全局异常映射 400/404/405 | 0.5 天 | B11/D01-D03 回归通过 |
| 本迭代 | P2-03 `userAgent` 字段 + 契约测试 | 0.2 天 | 详情抽屉显示 UA；API 契约断言字段 |
| 本迭代 | P2-05 登录失败原因细分 | 0.5 天 | 锁定/停用/密码错三类各一条审计与登录日志 |
| 本迭代 | P2-06 module/action 过滤 + 前端筛选补齐 | 1 天 | 按模块/动作过滤命中；前端 E2E |
| 本迭代 | P2-07/P2-08 写入指标 + `extra` 结构化截断 | 0.5 天 | 注入失败可见指标；超长 extra 不丢审计 |
| 后续 | P2-04/P2-09/P2-10/P2-11；P3 全部 | 2–3 天 | 按条补用例 |
| 不做 | 删除/清空审计、请求体全量、哈希链、SIEM、分区 | — | 与 `audit-design.md` 的“明确不做”一致；有合规条款再评估 |

---

## 7. 附录

### 7.1 证据文件

| 文件 | 内容 |
|---|---|
| `.dshwolf/audit-module/probe.ps1` | 可重跑的 53 例接口探测（cookie jar + CSRF + 清理） |
| `.dshwolf/audit-module/probe-results.tsv` | 逐例结果（PASS/FAIL、HTTP、code、片段） |
| `.dshwolf/audit-module/probe-summary.txt` | 汇总（total/pass/fail） |
| `.dshwolf/audit-module/DbCheck.java` | 审计量、extra 空值、category/result、触发器、约束、`approval_app` 权限 |
| `.dshwolf/audit-module/DbQuery.java` | 任意只读 SQL 取证 |
| `.dshwolf/audit-module/mvn-test.log` | 196/196 全绿原始日志 |
| `.dshwolf/audit-module/vue-tsc.log` | 前端类型检查 exit 0 |
| `.dshwolf/audit-module/vue-build.log` | `vite build` 沙箱 EPERM 原始日志 |
| `spring/target/run-dev.log` | 实测期间服务端日志（异常类型、SQL） |

### 7.2 复现命令

```powershell
# L1：单测（H2，不碰 dev 库）
cd spring; mvn -B test

# L2：接口实测（需后端已在 127.0.0.1:8080 运行）
powershell -NoProfile -ExecutionPolicy Bypass -File .dshwolf\audit-module\probe.ps1

# L3：前端类型检查
cd vue; pnpm exec vue-tsc --noEmit
# vite build 在沙箱内会被 esbuild EPERM 阻断，需在非沙箱环境补跑
pnpm build

# L4：DB 直查（只读；密码走环境变量，不写进脚本）
$env:DB_URL='jdbc:postgresql://192.168.109.100:5432/approval_dev'
$env:DB_USER='approval_dev'
$env:DB_PASS='<dev 密码>'
java -cp "$env:USERPROFILE\.m2\repository\org\postgresql\postgresql\42.7.11\postgresql-42.7.11.jar" `
  .dshwolf\audit-module\DbCheck.java
```

### 7.3 环境事实与限制

- **dev 库 admin 密码**：库内为 `DevAdmin@12345`；工作区 `application-dev.yml` 写 `Admin@123456`，与库内哈希不符。实测使用 `DevAdmin@12345`；按文档启动会登录失败，连续试错会触发验证码。建议 dev 密码移出仓库或重建库统一。
- **`approval_app` 授权**：dev 库四项权限全 false，无法验证生产上“SELECT/INSERT 保留、UPDATE/DELETE 撤销”；生产上线前必须用 `approval_app` 复核。
- **vite build**：沙箱禁止 esbuild 管道 stdio，`spawn EPERM` 是环境边界，不是代码失败；需在非沙箱环境补跑。
- **403/400 不落审计**：审计时依据 Spring Security 方法拦截器先于 `AuditAspect` 的静态顺序判断；已在 §8 通过全局异常兜底审计修复，并有 `forbiddenWriteIsAudited`/`invalidRequestIsAudited` 用例。
- **探针残留**：活跃用户/部门已清理为 0；审计与登录日志按只追加保留 8 + 6 行，属产品设计，不物理删除。生产排障可用 `approval_ro` 按 `actor_name like 'auditprobe_%'` 定位。

---

## 8. 修复记录（2026-12-13）

> 范围：§4 的 P1/P2（来源 IP 伪造按用户要求不做；保留清理按用户选择改为“全量清空重建脚本”，不引入定时任务/归档）。

| 问题 | 处理 | 关键文件 | 验证 |
|---|---|---|---|
| P1-02 `extra` 从未写入 | 角色权限、用户状态/角色/部门主管/状态变更写 before/after；`extra` 超限退化为合法 JSON | `RoleService`、`UserService`、`DepartmentService`、`AuditService` | `AuditTrailTest.roleUpdateWritesBeforeAndAfter`、`AuditServiceJsonTest` |
| P1-03 保留清理未落地 | 不做定时清理；新增 owner/DBA 执行的 `deploy/reset-audit-data.sql`（truncate + restart identity） | `deploy/reset-audit-data.sql` | SQL 语法复核；不在应用启动时执行 |
| P1-04 无导出 | 审计/登录日志流式 CSV，独立权限码，CSV 注入转义，导出动作写审计；前端加导出按钮 | `AuditLogController`、`LoginLogController`、`CsvExporter`、`api/audit.ts`、`api/loginLogs.ts`、两个 Vue 页面、`V31` | `AuditTrailTest.auditExport...`、`loginLogExport...`、`CsvExporterTest` |
| P2-01 认证事件 category 错误 | `categoryOf` 加 `PASSWORD_*`；V31 按 event_type 回填历史 AUTH | `AuditService`、`V31` | DB 实测 LOGIN/PASSWORD/SESSION 全部 AUTH；`AuditServiceCategoryTest` |
| P2-02 400/405 落 500 | 全局异常补 400/404/405；坏 JSON 400 | `GlobalExceptionHandler` | `invalidQueryTimeReturnsBadRequest`、`unsupportedAuditMethodReturnsMethodNotAllowed` |
| P2-03 `userAgent` 缺失 | `AuditLogView` 补字段 | `AuditLogView` | `auditViewExposesUserAgent` |
| P2-04 `REVOKED_ONLY` | 改为 `SKIPPED`；V31 回填历史值 | `AdminSessionController`、`V31` | 代码/文档口径统一 |
| P2-05 登录失败原因不可区分 | 锁定/停用/密码错分别写原因，密码错仍用统一文案防枚举 | `AuthController` | `AuthControllerFailureReasonTest` |
| P2-06 缺 module/action 过滤 | 接口与前端补 module/action（并补 targetType/targetId/traceId 前端筛选） | `AuditLogController`、`AuditQueryService`、`AuditLogView.vue` | `auditQueryFiltersByModuleAndAction` |
| P2-07 写入失败不可观测 | `approval.audit.write.failure` 计数器 | `AuditService` | 代码审查；失败路径仍不抛出 |
| P2-08 extra 截断破坏 jsonb | 超限退化为 `{"truncated":true,...}` 合法 JSON | `AuditService` | `AuditServiceJsonTest` |
| P2-09 夹具用已下线 USER | 审计用例改用 STAFF，H2 补 STAFF 角色 | `AuditTrailTest`、`h2/data.sql` | 目标用例全绿 |
| P2-10 高敏读取无留痕 | 审计/登录日志查询写应用日志 + 计数器；未做告警平台 | `AuditLogController`、`LoginLogController` | 日志可见；告警仍为后续 |
| P2-11 403/400 不落审计 | 全局异常对 403/校验失败写 `ACCESS_DENIED`/`REQUEST_INVALID`，写失败不递归 | `GlobalExceptionHandler` | `forbiddenWriteIsAudited`、`invalidRequestIsAudited` |

**验证结果**

- 目标测试：`AuditTrailTest` 16 个、`AuditServiceCategoryTest` 2 个、`AuditServiceJsonTest` 2 个、`AuthControllerFailureReasonTest` 2 个、`CsvExporterTest` 2 个，全绿。
- 全量：`mvn -B test` **226/226 全绿**（日志 `.dshwolf/audit-module/mvn-full-green-final2.log`；以最终运行汇总为准）。
- 前端：`pnpm exec vue-tsc --noEmit` exit 0。
- V31：dev 库 `flyway_schema_history` 记录 version 31 success；历史 LOGIN/PASSWORD/SESSION 已回填 AUTH，`REVOKED_ONLY` 已回填 SKIPPED；导出权限码已插入并授予 ADMIN。
- 迁移编号：发现并发的路由唯一索引迁移也占用 V31，已重命名为 `V32__route_unique_ignore_deleted.sql`，避免 Flyway 重复版本；V31 保持 audit 修复，V32 为路由索引修复。

**未做（明确边界）**

- 来源 IP 伪造（P1-01）按用户要求不修。
- 定时保留清理、归档、分区、哈希链、SIEM 外发、告警平台：不做；保留清理由运维重置脚本替代。
- P3 非本轮范围；其中登录日志 `like`/默认 20/userId 已顺带处理。



