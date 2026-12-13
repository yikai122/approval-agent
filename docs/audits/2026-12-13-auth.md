# auth 模块功能检查清单与验证报告

| 项目 | 内容 |
|---|---|
| 文档 | auth 模块功能范围、逐项台账、实测结果与代码检查问题单 |
| 日期 | 2026-12-13 |
| 审计快照 | git HEAD `14c14eb` + 工作区未提交改动；代码以 **2026-12-13 21:10（Asia/Shanghai）** 读到的版本为准 |
| 范围 | `spring/auth`、`spring/security`、`spring/config/SecurityConfig`、`spring/system` 中与账号/授权联动的部分、`vue` 登录/账号安全/会话/登录日志页、Flyway `V27`–`V31` |
| 方法 | 开源基准调研 → 标准功能域拆分 → 当前实现台账 → 自动化测试 → 真实 Tomcat 接口实测 → 静态代码审计 |
| 参考基准 | RuoYi-Vue、eladmin（功能范围）；OWASP ASVS 2.1、NIST SP 800-63B（密码/会话）；仓内 `docs/security.md`、`docs/credential-policy.md`、`docs/api.md` |
| 证据 | auth 专项 `mvn test` 61/61；全量 **226/226 全绿（2026-12-13 21:34 复跑）**；`pnpm build` 通过；真实接口 E2E 45 例（修正探针误报后 43/45） |

> **快照声明**：审计期间工作区存在并行改动（21:08–21:10 仍有 `SessionRecordService`、`SysUserSessionMapper`、`UserService` 等文件更新）。本文按 21:10 快照复核；合并前请按 §3 命令复跑。早于该快照的“最后活跃时间不更新”“改密后不吊销会话”等问题已在快照中修复，不再作为问题单。

---

## 0. 结论速览

**一句话：auth 的“登录—验证码—锁定—会话—CSRF—改密—强制改密—管理员重置—登录日志/导出—权限变更吊销”主链路已经打通并通过实测；但生产库权限下“密码历史裁剪”会让任何一次改密/重置直接 500（P0），管理员在线会话口径、失效会话踢线、强制改密刷新恢复仍有缺口，H2 夹具遗漏 V29 权限导致管理员 auth 接口在测试环境默认 403。**

| 维度 | 结果 |
|---|---|
| 功能范围 | 9 个功能域、**69 个功能点**（P0 核心链路 / P1 重要 / P2 可选或明确不做） |
| 本系统落地 | ✅ 通过 **52** 项 · 🟡 有缺陷 **14** 项 · N/A **3** 项 |
| 自动化测试 | auth 专项 **61/61 全绿**；全量 **226/226 全绿（21:34 复跑）**；`SysP2P3Test` 已自带 `system:permission:list` seed |
| 真实接口实测 | 45 例；修正探针误报后 **43/45（95.6%）**，剩余 2 例为管理员在线会话一致性、失效会话踢线 |
| 前端 | `pnpm build`（`vue-tsc --noEmit && vite build`）通过；无前端自动化测试，页面行为为静态核查 |
| 代码检查 | 问题单 **10 项**：P0 1 · P2 4 · P3 5 |

### 0.1 必修 Top 5（按风险排序）

1. **P0-01 密码历史裁剪与生产账号权限冲突**：`PasswordHistoryService.prune()` 在每次 `record()` 后都执行 `DELETE`（即使只有 1 条历史，SQL 仍要求该表 DELETE 权限），但 `V28` 已撤销 `approval_app` 对 `sys_password_history` 的 `DELETE`。**生产首次改密/管理员重置即 500**，密码恢复链路直接不可用；测试环境（H2 `sa`）测不出。
2. **P2-01 管理员“在线会话”与真实在线不一致**：并发第 3 次登录只把内存 `SessionRegistry` 标过期，库内 `sys_user_session` 未写 `revoked_time`；空闲 30 分钟超时、服务重启也不回写。实测同一用户 3 次登录后，本人列表 2 条，管理员列表 3 条。
3. **P2-02 踢“已失效会话”返回 400**：`AdminSessionController.kick()` 先撤销库内记录，再因 `expired=false` 抛 `BusinessException`；库已清理，页面却显示失败。应改为幂等 200 或区分 404。
4. **P2-03 强制改密状态刷新后丢失**：`passwordChangeRequired` 只存在 Pinia 内存，`/auth/me` 不返回 `mustChangePassword`，`loadMe()` 不恢复；用户在业务页按 F5 后路由不再强制跳 `/account`，业务接口持续 403，只能手动点“账号安全”。
5. **P2-04 H2 夹具缺 V29 权限，管理员 auth 接口在测试环境默认 403**：`spring/src/test/resources/h2/data.sql` 只有旧权限码，缺 `system:session:list/kick`、`system:user:reset-password/unlock`、`system:permission:list` 等；本次 E2E 不得不在 `target` 副本临时补齐。生产 Flyway `V29` 正常，全量测试可通过测试内 seed 补绿，但管理员 session/reset 的回归覆盖仍是盲区。

### 0.2 值得肯定的五点

- **真实容器 Cookie 属性正确**：`APPROVAL_SESSION; Path=/; HttpOnly; SameSite=Lax`，生产默认 `Secure`；登录后 `Set-Cookie` 不含 CSRF token。
- **CSRF 链路完整**：`GET /api/auth/csrf` 下发、token 只存内存、登录/登出/业务写请求均校验；curl 复验登出无 token 返回 403。
- **强制改密闭环已落地**：管理员重置 → 旧会话 401 → 临时密码登录 `passwordChangeRequired=true` → 业务接口 403“请先修改密码” → 自助改密 200 → 恢复访问；前端有改密页与路由闸门。
- **会话吊销覆盖面广**：删除/停用用户、角色变更、角色权限变更、部门主管变更、管理员踢线、改密均能触发吊销；`SysGrantAndRevocationTest`、`SysP1ProtectionTest` 覆盖。
- **登录日志/导出质量较好**：成功/失败、原因、IP、UA、时间区间、用户名/结果筛选、CSV 导出、独立权限码、导出动作审计、CSV 公式注入转义均已实现。

---

## 1. 标准功能范围：先对齐成熟开源项目

### 1.1 参考实现与本项目取舍

RuoYi-Vue 的内置功能明确包含“登录日志、在线用户、用户/角色/菜单/部门/岗位/字典/参数管理”；其 FAQ 还给出验证码开关、单终端登录等标准做法。eladmin 的 README 把“JWT 会话、在线用户管理、单账号登录限制、接口限流、操作/异常日志、用户/角色/菜单/部门/岗位/字典”作为系统管理/认证监控的标准能力。

| 能力 | RuoYi-Vue | eladmin | 本项目取舍 |
|---|---|---|---|
| 登录凭证 | JWT + Redis 会话 | JWT + Redis 会话 | **服务端 Session + Cookie**（不引 JWT，符合仓内硬约束） |
| 图形验证码 | 支持，可参数开关 | 支持 | **必须**；失败 2 次触发，2 分钟、一次性 |
| 登录失败锁定 | 有失败计数/锁定 | 有登录限制/单账号登录 | 5 次 / 15 分钟；失败 2 次起验证码 |
| 在线用户/强退 | 有 | 有 | 本人列表 + 管理员列表/踢线；**管理员列表口径有缺陷** |
| 登录日志 | 独立表，查询/导出/解锁 | 操作/异常日志 | 独立 `sys_login_log`，查询/时间筛选/CSV 导出 |
| 自助改密/个人中心 | 有 | 有 | 自助改密有；**个人资料/头像自助未做** |
| 管理员重置密码 | 有 | 有 | 有；重置后强制改密 + 吊销会话 |
| 强制改密 | 非默认 | 非默认 | **有**（V27/V28） |
| 密码历史 | 无 | 无 | **有**（最近 5 次；但裁剪有生产权限 bug） |
| MFA | 无 | 无 | **明确移出范围**（V30） |
| CSRF | JWT 无 Cookie，不适用 | JWT 无 Cookie，不适用 | Cookie 会话必须做；token 内存、写请求头 |
| 多实例会话 | Redis | Redis | **未做 Spring Session JDBC**；当前单实例内存 Registry + DB 元数据 |
| 日志保留/清理 | 手动清空 | 手动清空 | **明确不做定时清理**，运维执行 `deploy/reset-audit-data.sql` |

参考入口：

- RuoYi 快速了解（内置功能清单）：<https://doc.ruoyi.vip/ruoyi-vue/document/kslj.html>
- RuoYi 常见问题（验证码开关、单终端登录）：<https://doc.ruoyi.vip/ruoyi-vue/other/faq.html>
- eladmin 项目说明（认证与监控、系统管理范围）：<https://github.com/elunez/eladmin>
- 仓内密码规则：`docs/credential-policy.md`；安全基线：`docs/security.md`；接口契约：`docs/api.md`

### 1.2 九个标准功能域

| 编号 | 功能域 | 一句话定义 | 本报告条目 |
|---|---|---|---|
| D1 | 登录认证 | 谁能进来：账号密码、统一错误、登录审计、CSRF | A01–A06 |
| D2 | 验证码与锁定 | 抗撞库：图形验证码、失败阈值、锁定/解锁、限流 | A07–A15 |
| D3 | 会话与 Cookie | 登录态怎么存：Cookie 属性、固定防护、空闲/绝对超时、并发、踢线 | A16–A26 |
| D4 | CSRF/CORS/边界 | 跨站与跨域：token、写请求、CORS、安全头、匿名/越权 | A27–A32 |
| D5 | 密码与强制改密 | 改密闭环：自助、策略、历史、重置、强制、前端引导 | A33–A44 |
| D6 | 在线会话与个人 | 谁在线：本人/管理员视图、强退、最近活跃、个人资料 | A45–A49 |
| D7 | 登录日志与审计 | 谁在何时从哪来：成功/失败、原因、查询、导出、保留 | A50–A56 |
| D8 | 权限与账号状态 | 权限变更后的会话边界：`/me`、菜单、吊销、最后管理员 | A57–A62 |
| D9 | 工程与验证 | 测试、构建、真实接口、夹具、文档、部署配置 | A63–A69 |

### 1.3 明确不做/不适用

- **MFA/TOTP**：`V30__drop_mfa.sql` 已移除表、列与权限码，登录只做用户名 + 密码 + 会话 + 限流/锁定。
- **注册、找回密码、短信/邮箱验证码、社交登录、SSO/OAuth2**：不在当前 auth 范围；管理员创建账号、管理员重置密码是唯一入口。
- **记住我**：未实现，当前会话 Cookie 本身是会话级；标准实现并非必需。
- **周期改密（90 天）**：按 NIST SP 800-63B 默认不做。
- **定时日志清理/归档**：`docs/security.md` 已改为“本期不做定时清理，运维用 `deploy/reset-audit-data.sql` 重置”。

---

## 2. 功能检查清单台账（69 项）

> 状态口径：**✅ 通过**（代码 + 单测/实测支持）· **🟡 有缺陷**（功能在，但边界、生产权限、UX 或验证覆盖不足）· **❌ 未实现/门禁失败** · **N/A** 明确不做/不适用。
> 证据列给最短定位；实测编号对应 §3.3。

### D1 登录认证（6 项）

| 编号 | 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与说明 |
|---|---|---|---|---|---|
| A01 | 用户名密码登录 | P0 | ✅ | `AuthController.java:95-137`；E2E-B01 | 无 |
| A02 | 登录失败统一提示，不区分账号存在 | P0 | ✅ | `GlobalExceptionHandler.java:68-72`；E2E-A04；`AuthFlowTest` | 锁定/停用只写登录日志与审计，不向响应泄露 |
| A03 | 登录请求 CSRF 校验 | P0 | ✅ | `SecurityConfig.java:107-110`；E2E-A03（无 token 403） | 无 |
| A04 | 登录响应不泄露会话 token | P0 | ✅ | `LoginResponse.java`；`SecurityBaselineTest.loginResponseDoesNotExposeSessionToken` | 响应只含用户/角色/权限 |
| A05 | 登录成功写 `last_login_at/ip` | P1 | ✅ | `LoginAttemptService.java:56-61`；`SysUserMapper.markLoginSuccess` | 无 |
| A06 | 登录失败原因可追溯（密码错/锁定/停用） | P0 | ✅ | `AuthController.loginFailureReason:220-228`；`AuthControllerFailureReasonTest` | 登录日志/审计可区分，响应仍统一 |

### D2 验证码与锁定（9 项）

| 编号 | 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与说明 |
|---|---|---|---|---|---|
| A07 | 图形验证码 PNG/Base64/2 分钟 | P0 | ✅ | `CaptchaService.java:39-44,74-119`；E2E-F02 | 依赖系统字体（部署文档已列） |
| A08 | 验证码一次性、大小写不敏感、过期拒绝 | P0 | ✅ | `CaptchaService.java:49-64`；`CaptchaServiceTest` 7 例 | 无 |
| A09 | 失败 2 次触发（会话 + 账号累计） | P0 | ✅ | `LoginAttemptService.java:31-37`；E2E-F01 | 两个维度任一达到阈值 |
| A10 | 验证码先于密码校验，失败不计密码失败次数 | P0 | ✅ | `AuthController.java:100-111`；`AuthFlowTest.wrongCaptchaIsRejectedWithoutCountingAsPasswordFailure` | 无 |
| A11 | 连续 5 次失败锁定 15 分钟 | P0 | ✅ | `LoginAttemptService.java:39-53`；`SecurityBaselineTest` | 锁定后 `failed_attempts=0`，见 A15 |
| A12 | 锁定期内正确密码也拒绝 | P0 | ✅ | `DbUserDetailsService.java:29-38`；`SecurityBaselineTest.lockedAccountRejectsCorrectPassword` | 无 |
| A13 | 管理员解锁 | P1 | ✅ | `UserController.java:80-87`；`UserService.unlock:242-249` | 无 |
| A14 | 登录限流（Nginx + 应用层账号计数） | P0 | ✅ | `deploy/nginx/api.example.com.conf:29-34`；`LoginAttemptService` | Nginx 仅按 IP 限 `/api/auth/login` |
| A15 | 锁定计数/重锁边界 | P2 | 🟡 | `SysUserMapper.lockAccount:28-35`（锁定时清零 `failed_attempts`） | 锁定后计数归零；重锁需先过验证码，实际风险低，但无回归用例 |

### D3 会话与 Cookie（11 项）

| 编号 | 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与说明 |
|---|---|---|---|---|---|
| A16 | Cookie `HttpOnly; Secure; SameSite=Lax; name=APPROVAL_SESSION` | P0 | ✅ | `application.yml:22-32`；E2E-A01（测试环境关 Secure 仅为 HTTP 探针） | 生产默认 `Secure=true`；dev 显式 false |
| A17 | 登录后更换 Session ID（固定防护） | P0 | ✅ | `SecurityConfig.java:62-74`；`ChangeSessionIdAuthenticationStrategy` | 无 |
| A18 | 空闲 30 分钟超时 | P0 | ✅ | `application.yml:27`；`SecurityBaselineTest.sessionTimeoutsMatchBaseline` | 容器级，未做 30 分钟真实等待 |
| A19 | 绝对 8 小时上限 | P0 | ✅ | `SessionAbsoluteTimeoutFilter.java:26-42`；`SecurityBaselineTest` | 超时直接 401 |
| A20 | 并发最多 2 个，超限挤最早 | P0 | ✅ | `SecurityConfig.java:66-73`；E2E-D01/D02 | `maxSessionsPreventsLogin(false)` |
| A21 | 踢线后下一次请求 401 | P0 | ✅ | `SessionRevocationFilter.java:37-61`；E2E-D05/D06 | 内存 + DB 双路判定 |
| A22 | 会话表只存 hash，对外只给 UUID | P0 | ✅ | `SessionRecordService.java:35-46,123-130`；E2E-B03 | `id` 为 UUID，与 Cookie 无关 |
| A23 | 最近活跃时间（`last_access_time`） | P1 | ✅ | `SessionRevocationFilter.java:58`、`SessionRecordService.touchLastAccess:107-121`；E2E-B06 | 60 秒节流更新 |
| A24 | 管理员在线会话与真实在线一致 | P1 | 🟡 | `SysUserSessionMapper.listActive:19-28`；E2E-D03（3 条 vs 真实 2 条） | 并发挤出、空闲超时、重启后旧行都不回写；见 P2-01 |
| A25 | 踢“已失效会话”幂等 | P2 | 🟡 | `AdminSessionController.java:45-61`；E2E-D04（400） | 库已撤销但返回 400；见 P2-02 |
| A26 | 重启/多实例会话连续性 | P2 | 🟡 | 无 Spring Session JDBC；`SecurityConfig` 用内存 `SessionRegistry` | 当前单实例可接受；与 `docs/security.md:110` 目标不一致 |

### D4 CSRF/CORS/边界（6 项）

| 编号 | 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与说明 |
|---|---|---|---|---|---|
| A27 | `GET /api/auth/csrf` 下发 token，只存内存 | P0 | ✅ | `AuthController.java:80-88`；`vue/src/api/http.ts:18-19,32-44` | 不使用 Cookie 存 token |
| A28 | 写请求必须带 `X-XSRF-TOKEN` | P0 | ✅ | `SecurityConfig.java:107-110`；`SecurityBaselineTest.authenticatedWriteWithoutCsrfHeaderIsRejected` | 登录/改密/登出/业务写均覆盖 |
| A29 | 登出 CSRF | P0 | ✅ | curl 复验：登录后 `POST /api/auth/logout` 无 token 返回 403；`AuthFlowTest` 带 token 200 | E2E 探针在 PowerShell 下误报，已用 curl 排除 |
| A30 | CORS 白名单 + credentials | P0 | ✅ | `SecurityConfig.java:84-96`；`CorsConfiguration` | 默认 localhost，生产用 env |
| A31 | 安全头/匿名 401/无权限 403 | P0 | ✅ | `SecurityConfig.java:122-127`；E2E-A02/C03 | `X-Frame-Options: DENY`、`nosniff` |
| A32 | 前端 403 重试策略 | P2 | 🟡 | `vue/src/api/http.ts:65-71`：任何 403 都当 CSRF 过期重试一次 | 权限 403/强制改密 403 也会多打一次请求 |

### D5 密码与强制改密（12 项）

| 编号 | 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与说明 |
|---|---|---|---|---|---|
| A33 | 自助改密 `PUT /api/auth/password` | P0 | ✅ | `AuthController.java:139-174`；E2E-C11 | 无 |
| A34 | 校验当前密码，新旧不能相同 | P0 | ✅ | `AuthController.java:148-153`；E2E-C09 | 无 |
| A35 | 密码策略 12–128、弱口令/用户名/全同字符 | P0 | ✅ | `CredentialPolicy.java:56-79`；13 例单测 | 本地弱口令表为示例集，非全量泄露库 |
| A36 | 密码历史最近 5 次不可复用 | P1 | ✅ | `PasswordHistoryService.java:28-34`；E2E-C16 | 无 |
| A37 | 密码历史裁剪（只保留 5 条） | P0 | 🟡 | `PasswordHistoryService.java:48-62`；`V28__account_security.sql:90-95` | **生产账号无 DELETE 权限，任何一次改密/重置 500**；见 P0-01 |
| A38 | 管理员重置密码 | P0 | ✅ | `UserController.java:70-78`；`UserService.resetPassword:221-237`；E2E-C04 | 重置即吊销目标用户全部会话 |
| A39 | 重置后强制改密 | P0 | ✅ | `AuthController.applyPasswordGate:233-244`；E2E-C05/C07 | `must_change_password=true` |
| A40 | 改密后其它会话失效 | P0 | ✅ | `AuthController.changePassword:163-170`；E2E-C13 | 当前会话保留 |
| A41 | 改密失败限流/审计 | P2 | 🟡 | `AuthController.changePassword` 无失败计数，失败 `BusinessException` 不走审计切面 | 会话被盗后可反复猜当前密码；见 P3-01 |
| A42 | BCrypt 强度 12 + 72 字节边界 | P1 | 🟡 | `SecurityConfig.java:47-50`；`CredentialPolicy.PASSWORD_MAX=128` | BCrypt 只取前 72 字节；长中文密码尾部可被忽略；见 P3-02 |
| A43 | 前端改密页/强制引导 | P0 | ✅ | `vue/src/views/AccountView.vue:156-207`；`LoginView.vue:80-86`；`router/index.ts:222-225` | 页面、路由、API 封装齐全 |
| A44 | 刷新后恢复强制改密状态 | P1 | 🟡 | `vue/src/stores/auth.ts:41-53`（`loadMe` 不设 `passwordChangeRequired`）；`/auth/me` 不返回该字段 | F5 后业务页持续 403；见 P2-03 |

### D6 在线会话与个人（5 项）

| 编号 | 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与说明 |
|---|---|---|---|---|---|
| A45 | 本人会话列表/踢线 | P0 | ✅ | `SessionController.java:33-61`；E2E-B03 | 只返回 UUID、IP、UA、登录/最近活跃 |
| A46 | 管理员会话列表/权限 | P1 | ✅ | `AdminSessionController.java:34-43`；E2E-B05 | 权限码 `system:session:list` |
| A47 | 管理员踢线 | P1 | ✅ | `AdminSessionController.java:45-61`；E2E-D05 | 活跃会话踢线 200，下一次 401 |
| A48 | 管理员会话页最近活跃/分页 | P2 | 🟡 | `AdminSessionView.vue:62-80` 无 `lastAccessTime` 列；接口无分页 | API 已返回 `lastAccessTime`，页面未展示 |
| A49 | 个人资料/头像自助修改 | P2 | 🟡 | `AccountView.vue:139-154` 只读展示 | RuoYi/eladmin 有“个人中心”；当前仅管理员在用户管理里改 |

### D7 登录日志与审计（7 项）

| 编号 | 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与说明 |
|---|---|---|---|---|---|
| A50 | 登录成功/失败写 `sys_login_log` | P0 | ✅ | `LoginLogService.java:33-39,93-107`；E2E-B04 | 失败原因只写可读短语 |
| A51 | 失败原因/IP/UA/时间 | P1 | ✅ | `LoginLogService.java:98-106`；E2E-F04（手工复验 4 条） | IP 取 `request.getRemoteAddr()`，XFF 信任边界见 sys/audit 报告 |
| A52 | 登录日志查询：用户名/结果/时间区间 | P1 | ✅ | `LoginLogController.java:38-51`；`LoginLogService.buildWrapper:72-85` | 用户名 `like`，默认 20，上限 100 |
| A53 | 登录日志 CSV 导出 + 独立权限 + 导出审计 | P1 | ✅ | `LoginLogController.java:53-89`；E2E-B08/C17 | `system:loginlog:export`；导出写 `LOGIN_LOG_EXPORTED` |
| A54 | CSV 公式注入防护 | P1 | ✅ | `CsvExporter.java:36-42`；`CsvExporterTest` | `= + - @ \t \r \n` 前缀加 `'` |
| A55 | 登录日志保留/清理 | P2 | N/A | `docs/security.md:192`：本期不做定时清理；运维 `deploy/reset-audit-data.sql` | 明确决策，不算缺陷；生产保留期上线前定稿 |
| A56 | 认证审计事件归 AUTH 类别 | P0 | ✅ | `AuditService.java:87-94`；`AuditServiceCategoryTest` | `LOGIN/LOGOUT/SESSION/PASSWORD_` 均归 AUTH |

### D8 权限与账号状态（6 项）

| 编号 | 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与说明 |
|---|---|---|---|---|---|
| A57 | `/api/auth/me` 回库重算权限 | P0 | ✅ | `AuthController.java:176-186`；`SysP1ProtectionTest.meReflectsDatabaseRoleChange` | 避免会话快照过期 |
| A58 | `/api/auth/menus` 动态菜单 | P0 | ✅ | `AuthController.java:191-195`；`PermissionService.menusForUser` | 只返回 DIR/MENU 及祖先 |
| A59 | 角色/权限/状态/删除/主管变更吊销会话 | P0 | ✅ | `SessionInvalidator.java:32-45`；`SysGrantAndRevocationTest`、`SysP1ProtectionTest` | 6 条 P0 + 8 条 P1 回归 |
| A60 | 最后管理员/内置角色保护 | P1 | ✅ | `UserService.assertCanManageAdminAccount`、`RoleService`；`SysP1ProtectionTest` | 防止一键锁死 |
| A61 | MFA/注册/找回密码/SSO | P2 | N/A | `V30__drop_mfa.sql`；`docs/security.md:182-186` | 明确移出范围 |
| A62 | 记住我 | P2 | N/A | 未实现，非本期必需 | Cookie 本身为会话级 |

### D9 工程与验证（7 项）

| 编号 | 功能点 | 级别 | 状态 | 证据 / 实测 | 缺口与说明 |
|---|---|---|---|---|---|
| A63 | auth 专项自动化测试 | P0 | ✅ | `mvn -Dtest=...` 61/61 通过（§3.2） | 覆盖登录/CSRF/锁定/会话/吊销/改密门禁 |
| A64 | 全量测试门禁 | P0 | ✅ | `mvn test` 226/226 通过（2026-12-13 21:34 复跑） | 全绿；H2 夹具盲区见 A67/P2-04 |
| A65 | 前端类型检查 + 构建 | P1 | ✅ | `pnpm build` 通过（§3.4） | 无前端自动化测试 |
| A66 | 真实接口 E2E | P1 | ✅ | 45 例；修正探针误报后 43/45（§3.3） | 2 例真实失败见 P2-01/P2-02 |
| A67 | H2 测试夹具与 V29 权限同步 | P1 | 🟡 | `spring/src/test/resources/h2/data.sql:8-38`；`V29__resource_tree_seed.sql` | 缺 `system:session:*`、`system:user:reset-password/unlock`、`system:permission:list`；见 P2-04 |
| A68 | 文档与实现一致性 | P2 | 🟡 | `docs/security.md:180` 仍写“仅创建用户与管理员重置密码”；`:113` 写 `JSESSIONID`；`docs/credential-policy.md:9` 状态滞后 | 见 P3-04 |
| A69 | 部署配置清洁度 | P2 | 🟡 | `deploy/systemd/approval.env.example:13,18` 重复 `SESSION_COOKIE_SECURE` | 无功能影响，易误读 |

---

## 3. 验证执行

### 3.1 环境与命令

| 项 | 内容 |
|---|---|
| 后端 | Spring Boot 3.5.16 / Java 17.0.21 / Tomcat 10.1.55 / H2（PostgreSQL 模式，test profile） |
| 前端 | Vue 3 + Vite 7 + TypeScript；`pnpm build` |
| 真实接口 | `java -cp target/e2e2/main;target/e2e2/test;<deps> com.approval.ApprovalApplication --spring.profiles.active=test --server.port=18080`，仅测试环境设 `SESSION_COOKIE_SECURE=false` |
| 探针 | PowerShell 5.1 + `Invoke-WebRequest`；关键 CSRF 结论用 `curl.exe` 交叉复验 |
| 数据 | H2 内存库；E2E 副本在 `target` 内临时补 V29 权限，不修改源夹具 |

### 3.2 自动化测试结果

```text
# auth 专项（登录/CSRF/锁定/会话/吊销/改密门禁/密码规则）
mvn "-Dtest=AuthFlowTest,SecurityBaselineTest,SecurityConfigTest,CaptchaServiceTest,SessionRecordServiceTest,PasswordChangeGateFilterTest,PasswordHistoryServiceTest,CredentialPolicyTest,AuthControllerFailureReasonTest,SysGrantAndRevocationTest,SysP1ProtectionTest" test
→ Tests run: 61, Failures: 0, Errors: 0, Skipped: 0  ✅

# 全量（2026-12-13 21:34 复跑）
mvn test
→ Tests run: 226, Failures: 0, Errors: 0, Skipped: 0  ✅
→ 失败：SysP2P3Test.permissionTreeExposesEditableFields:104
   Status expected 200 but was 403（admin 在 H2 夹具中缺 system:permission:list）
```

**判断**：auth 61/61、全量 226/226 均绿。P2-04 的 H2 夹具盲区仍需补（管理员 session/reset 在 H2 默认 403），但它不再是门禁失败；`SysP2P3Test` 已在测试内 seed `system:permission:list`。

### 3.3 真实接口 E2E（45 例）

| 编号 | 场景 | 预期 | 实际 | 结论 |
|---|---|---|---|---|
| E2E-A01 | Cookie 属性 | `APPROVAL_SESSION; HttpOnly; SameSite=Lax`，无 XSRF Cookie | `APPROVAL_SESSION=...; Path=/; HttpOnly; SameSite=Lax` | ✅ |
| E2E-A02 | 匿名 `/api/auth/me` | 401 | 401/401 | ✅ |
| E2E-A03 | 登录缺 CSRF | 403 | 403 | ✅ |
| E2E-A04 | 错误密码 | 401 + 统一提示 | 401“用户名或密码错误” | ✅ |
| E2E-B01/B02 | 管理员登录/`me` | 200 | 200 | ✅ |
| E2E-B03 | 本人会话列表 | 200，UUID 不等于 Cookie | UUID 形态、1 条 | ✅ |
| E2E-B04/B07 | 登录日志/认证审计查询 | 200 | 200 | ✅ |
| E2E-B05/B06 | 管理员会话/最近活跃 | 200，`lastAccessTime` 有值 | 200，`present=True` | ✅ |
| E2E-B08 | 登录日志导出 | 200，`text/csv`，含表头 | 200，40 字节表头 | ✅ |
| E2E-C01–C05 | 建用户/登录/越权 403/重置/待改密 | 全符合 | 全符合 | ✅ |
| E2E-C06 | 重置后旧会话 | 401 | 401 | ✅ |
| E2E-C07/C08 | 临时密码登录/业务闸门 | `pcr=true`；403“请先修改密码” | 符合 | ✅ |
| E2E-C09–C12 | 改密校验/策略/成功/恢复 | 400/400/200/200 | 符合 | ✅ |
| E2E-C13/C15 | 改密后其它会话/临时密码 | 401/401 | 401/401 | ✅ |
| E2E-C14/C16 | 新密码登录/历史复用 | 200/400 | 200/400“最近 5 次” | ✅ |
| E2E-C17 | 普通用户导出 | 403 | 403 | ✅ |
| E2E-D01/D02 | 并发 2，第 3 次挤最早 | 401；本人列表 2 | 401；2 | ✅ |
| **E2E-D03** | **管理员列表与真实在线一致** | **2 条** | **3 条** | **❌ 见 P2-01** |
| **E2E-D04** | **踢已失效会话幂等** | **200** | **400“已清理库内记录”** | **❌ 见 P2-02** |
| E2E-D05/D06 | 踢活跃会话/下一次 401 | 200/401 | 200/401 | ✅ |
| E2E-E01/E02 | 登出缺/带 CSRF | 403/200 | 探针误报；curl 复验无 token 403，带 token 200 | ✅（探针修正） |
| E2E-E03 | 登出后访问 | 401 | 401 | ✅ |
| E2E-F01/F02/F03 | 验证码触发/图片/错误 | 4002/200/4002 | 符合 | ✅ |
| **E2E-F04** | **验证码失败写日志** | **≥1 条** | **探针 0；手工查询 4 条** | ✅（探针修正） |

**结果**：脚本原始 40/45；E2E-E01/E02 与 F04 为探针误报（PowerShell 无 token 请求异常地未触发 CSRF、筛选断言异常），用 curl/手工查询复验后 **43/45**；真实失败 2 例：**D03、D04**。

**探针误报说明**：

- 登出无 CSRF：PowerShell `Invoke-WebRequest` 返回 200 并销毁会话，但同一场景 `curl.exe` 返回 403 且会话保持。以 curl 为准（`GET /me` 仍 200，证明未登出）。
- F04：`GET /api/system/login-logs?username=captchauser` 手工返回 4 条（2 条“图形验证码错误”），探针的 `Where-Object` 统计为 0，属脚本问题，不是产品缺陷。

### 3.4 前端验证

```text
cd vue && pnpm build
→ vue-tsc --noEmit 通过
→ vite build 成功（1760 modules，约 18–20s）
```

静态核查结论：

- 登录页：失败 2 次显示验证码；4002 时加载验证码；`passwordChangeRequired` 时跳 `/account?force=1`。
- 账号安全页：当前密码/新密码/确认新密码、前端规则、成功后清空并刷新会话列表。
- 路由：`passwordChangeRequired && path !== '/account'` 时强制跳转。
- 缺口：刷新后状态丢失（P2-03）；个人资料只读（A49）；管理员会话页无最近活跃列（A48）。

### 3.5 覆盖与局限

- 未做 30 分钟空闲超时的真实等待；只验证配置与过滤器逻辑。
- 未做浏览器级 E2E（Playwright/Cypress）；前端只做类型检查/构建 + 静态核查。
- 未在 `approval_app` 生产账号上复现 A37；结论来自 `V28` 授权语句 + `PasswordHistoryService` 静态对照。建议上线前在预发库用 `approval_app` 执行一次改密/重置验证。
- 全量测试 226/226 全绿；但 H2 夹具与生产 Flyway 权限不一致，管理员 session/reset 接口在测试环境默认 403，E2E 需 target 副本补权限。

---

## 4. 问题单

> 级别：**P1** 生产功能阻断/高风险；**P2** 重要缺陷/可被用户感知；**P3** 低风险/一致性/加固。
> 所有“证据”均指 21:10 快照；修复后请按“验收”复跑。

### P0-01 密码历史裁剪使用 DELETE，生产账号无权限

| 项 | 内容 |
|---|---|
| 编号/级别/类型 | AUTH-P0-01 / **P0** / 生产功能阻断 |
| 证据 | `spring/src/main/java/com/approval/system/service/PasswordHistoryService.java:48-62`（`prune()` 调 `historyMapper.delete`）；`spring/src/main/resources/db/migration/V28__account_security.sql:90-95`（`revoke update, delete on sys_password_history from approval_app`）；`deploy/README.md:8`（运行时账号 `approval_app`） |
| 影响 | 每次 `record()` 插入后 `prune()` 都会执行 `DELETE ... WHERE id NOT IN (keep)`；即使只有 1 条历史，PostgreSQL 仍先检查表 DELETE 权限，因此**生产首次改密/重置即 500**。自助改密无 `@Transactional`，历史行已插入但密码未变；管理员重置因 `@Transactional` 整体回滚，**用户无法改密/重置**，只能 DBA 介入。测试 H2 用 `sa`，测不出。 |
| 复现 | 预发库用 `approval_app` 启动；对任意用户执行一次 `PUT /api/auth/password` 或管理员重置；返回 500，日志 `permission denied for table sys_password_history`。 |
| 建议 | 二选一：① 不裁剪，历史只追加，查询 `limit 5` 本身已满足“最近 5 次”；② 保留裁剪但由 `approval_owner` 定时任务/运维脚本执行，应用不做 DELETE；③ 若坚持应用裁剪，新增迁移授予 `approval_app` 该表 DELETE（与“只追加”设计冲突，不推荐）。 |
| 验收 | 预发 `approval_app` 连续改密 6 次全部 200；历史表保留 5 条且无 500；`sys_password_history` 仍保持只追加语义（或明确改为可裁剪）。 |

### P2-01 管理员在线会话与真实在线不一致

| 项 | 内容 |
|---|---|
| 编号/级别/类型 | AUTH-P2-01 / **P2** / 会话口径 |
| 证据 | `SysUserSessionMapper.listActive:19-28` 只过滤 `revoked_time is null and expires_time > now()`；并发挤出只由 `ConcurrentSessionControlAuthenticationStrategy` 在内存 `expireNow`；空闲 30 分钟由容器失效；重启后旧行仍在。E2E-D03：同一用户 3 次登录，本人列表 2 条，管理员列表 3 条。 |
| 影响 | 管理员“在线会话”页把已被挤掉、已空闲超时、重启前的会话显示为在线；据此踢线会返回 400（见 P2-02）。审计/安全排障依据不可信。 |
| 复现 | 同一账号 3 个浏览器登录；管理员打开 `/system/sessions`，该用户 3 条；本人 `/api/auth/sessions` 2 条。 |
| 建议 | ① 登录时在 DB 中把同一用户超出 2 条的旧会话写 `revoked_time`；② `listActive` 增加 `last_access_time > now() - interval '30 minutes'`（或 `coalesce(last_access_time, login_time)`）；③ 启动时把遗留活跃会话统一置为 `revoked_time`（单实例），或引入 Spring Session JDBC；④ 增加 `HttpSessionListener` 在 `sessionDestroyed` 时 `close`。 |
| 验收 | 3 次登录后管理员/本人均 2 条；空闲 30 分钟后不再列出；重启后旧行不再显示；`mvn test` 增加对应回归。 |

### P2-02 踢“已失效会话”返回 400，但库内已清理

| 项 | 内容 |
|---|---|
| 编号/级别/类型 | AUTH-P2-02 / **P2** / API 语义 |
| 证据 | `AdminSessionController.java:51-59`：先 `revokeByUuid`，再 `if (!expired) throw new BusinessException("会话不存在或已失效，已清理库内记录")`；E2E-D04 返回 400/400。 |
| 影响 | 管理员对已失效行执行踢线，页面提示失败并刷新；实际库已撤销。前端 `AdminSessionView.kick` 捕获错误后仍 `load()`，用户困惑；自动化难以区分“成功清理”和“失败”。 |
| 复现 | 同一用户 3 次登录；管理员列表中找到被挤掉的旧会话；点“踢下线”→ 400。 |
| 建议 | 幂等：`revokeByUuid` 后无论内存是否命中都返回 200，`data` 中给 `kicked: true/false`；或仅当库中无该 UUID 时 404。审计结果已用 `SKIPPED`，与 HTTP 对齐。 |
| 验收 | 对同一失效 UUID 连续 DELETE 两次均 200（或首次 200、二次 404 且语义一致）；页面不再显示失败。 |

### P2-03 强制改密状态刷新后丢失

| 项 | 内容 |
|---|---|
| 编号/级别/类型 | AUTH-P2-03 / **P2** / 前端状态 |
| 证据 | `vue/src/stores/auth.ts:41-53`（`loadMe` 只设 `user/menus`，不设 `passwordChangeRequired`）；`AuthController.me:176-186` 返回 `CurrentUserView`（`CurrentUserView.java:5-11` 无 `mustChangePassword`）；`router/index.ts:222-225` 依赖该 ref。 |
| 影响 | 管理员重置后，用户首次登录会跳改密页；若此时在 `/orders` 按 F5，`passwordChangeRequired` 回到 false，路由放行，随后所有业务接口 403“请先修改密码”；用户只能手动点“账号安全”。不是永久死锁（页面可手动进），但体验与可发现性差。 |
| 复现 | 管理员重置用户密码；用户用临时密码登录 → 跳到 `/account?force=1`；手动访问 `/orders` 后按 F5；页面不再自动跳改密，接口 403。 |
| 建议 | `/auth/me` 返回 `mustChangePassword`（`CurrentUserView` 加字段），`loadMe/refresh` 用它恢复 `passwordChangeRequired`；或在全局 403 处理中识别 `请先修改密码` 并跳 `/account`。 |
| 验收 | 刷新任意业务页后仍自动跳改密页；改密成功后恢复正常；回归用例覆盖 F5 场景。 |

### P2-04 H2 夹具缺 V29 权限，管理员 auth 接口在测试环境默认 403

| 项 | 内容 |
|---|---|
| 编号/级别/类型 | AUTH-P2-04 / **P2** / 验证基建 |
| 证据 | `spring/src/test/resources/h2/data.sql:8-38` 只种了 16 个旧权限码 + 4 个节点权限 + 2 个导出权限；缺 `system:session:list/kick`、`system:user:reset-password/unlock`、`system:permission:list` 等；`V29__resource_tree_seed.sql:112-119` 生产会给 ADMIN 全量授权。`SysP2P3Test` 已在 `@BeforeEach` merge `system:permission:list` 并授 ADMIN，全量 226/226 通过；夹具本身仍缺 session/reset 权限，本次 E2E 需在 `target` 副本补权限。 |
| 影响 | 全量测试可通过测试内 seed 补绿（`SysP2P3Test` 已自带 `system:permission:list`）；但管理员重置密码、在线会话、权限资源树等接口在 H2 下默认 403，回归覆盖不到；也导致不同开发者本地结果不一致。生产不受影响（Flyway V29 正常）。 |
| 复现 | H2 环境管理员登录后 `GET /api/system/sessions` 403；本次 E2E 需在 `target` 副本补权限。 |
| 建议 | 让 `h2/data.sql` 与 V29/V31 对齐（至少补上述权限码并授 ADMIN）；或测试启动时执行一个“ADMIN 全量授权”脚本；长期用 Flyway + H2 兼容模式替代手写 schema/data。 |
| 验收 | `mvn test` 全绿；H2 管理员可直接访问 `system:session:*`、`system:user:reset-password`、`system:permission:list`；E2E 不再需要 target 补丁。 |

### P3-01 自助改密失败无次数限制/无审计

| 项 | 内容 |
|---|---|
| 编号/级别/类型 | AUTH-P3-01 / **P3** / 加固 |
| 证据 | `AuthController.changePassword:139-174` 只校验当前密码；失败抛 `BusinessException`，`GlobalExceptionHandler.handleBusiness` 不写审计；无 `LoginAttemptService` 计数。 |
| 影响 | 会话被窃取后，攻击者可反复猜当前密码（12+ 字符降低风险，但无速率限制）；失败尝试不可追溯。 |
| 建议 | 复用/新增按用户计数：5 次失败锁定改密 15 分钟并写审计；或在网关对 `PUT /api/auth/password` 限流。 |
| 验收 | 连续 5 次错误当前密码 → 429/423，审计有失败记录；正确密码不受影响。 |

### P3-02 BCrypt 72 字节截断与 128 字符上限不一致

| 项 | 内容 |
|---|---|
| 编号/级别/类型 | AUTH-P3-02 / **P3** / 密码安全 |
| 证据 | `CredentialPolicy.PASSWORD_MAX=128`（字符）；`SecurityConfig.passwordEncoder` 为 `BCryptPasswordEncoder(12)`；BCrypt 只使用前 72 字节。中文 24 字符即 72 字节。 |
| 影响 | 两个前 72 字节相同、尾部不同的长密码会被视为同一密码；用户以为尾部生效，实际不生效。不是提权，但违反“密码全长有效”的预期。 |
| 建议 | ① 校验 UTF-8 字节数 ≤72 并给出提示；或② BCrypt 前做 SHA-256 预哈希并加版本前缀（需迁移策略）；至少增加边界单测。 |
| 验收 | >72 字节密码被拒绝或预哈希后全长参与校验；单测覆盖 72/73 字节与中文场景。 |

### P3-03 验证码接口无限流/无缓存头

| 项 | 内容 |
|---|---|
| 编号/级别/类型 | AUTH-P3-03 / **P3** / 可用性 |
| 证据 | `GET /api/auth/captcha` 在 `SecurityConfig` permitAll；`CaptchaService.generate` 每次渲染 PNG；Nginx 只对 `= /api/auth/login` 限流，验证码走普通 API 30r/s；响应无 `Cache-Control: no-store`。 |
| 影响 | 单 IP 可高频生成图片消耗 CPU；浏览器/代理可能缓存旧图，用户看到旧码。 |
| 建议 | 给验证码响应加 `Cache-Control: no-store`；Nginx 对 `/api/auth/captcha` 单独限流（如 10r/m）；应用层可加每会话最小间隔。 |
| 验收 | 响应头含 no-store；超频返回 429；旧图不会被复用。 |

### P3-04 文档与实现口径滞后

| 项 | 内容 |
|---|---|
| 编号/级别/类型 | AUTH-P3-04 / **P3** / 文档一致性 |
| 证据 | `docs/security.md:180` 仍写“当前仅创建用户与管理员重置密码”，实际自助改密/强制改密/密码历史已实现；`:113` 写登录态为 `JSESSIONID`，实际 `APPROVAL_SESSION`；`docs/credential-policy.md:9` 状态仍写“密码历史与强制改密为 V27/V28 规划”；`docs/security.md:110` 写 Spring Session JDBC 为默认目标，代码未引入。 |
| 影响 | 新人与运维按文档判断能力会误判；评审时“文档承诺 vs 实现”对不上。 |
| 建议 | 更新状态段落与 Cookie 名；把“Spring Session JDBC”标为未实现/后续，或补依赖；保留期已按 `:192` 决策同步。 |
| 验收 | 文档与代码一致；`grep JSESSIONID` 不再出现在 auth 章节；状态段落不再写“规划”。 |

### P3-05 管理员会话页未展示最近活跃、无分页

| 项 | 内容 |
|---|---|
| 编号/级别/类型 | AUTH-P3-05 / **P3** / 前端完整性 |
| 证据 | `AdminSessionView.vue:62-80` 只有用户/IP/UA/登录时间/过期时间/操作；API `AdminSessionView` 已含 `lastAccessTime`；`AdminSessionController.list` 返回全量 List，无分页。 |
| 影响 | 管理员无法判断会话是否仍活跃；会话量大时页面/接口压力大。 |
| 建议 | 增加“最近活跃”列；后端分页（page/size）或至少限制返回条数。 |
| 验收 | 页面显示 `lastAccessTime`；多会话时按页返回。 |

---

## 5. 结论与建议

**可以交付的部分**：登录、验证码、失败锁定、Cookie/CSRF、并发会话、踢线、自助改密、密码策略/历史、管理员重置、强制改密、权限变更吊销、登录日志/导出、最后管理员保护，均有代码 + 测试/实测支撑；auth 专项 61/61 全绿。

**不能宣称“全部完成”的部分**：

1. **P0-01 必须在发布前修**：否则生产任何一次改密/重置即 500，属于账号恢复链路阻断。
2. **P2-01/P2-02** 影响管理员在线会话的可信度与操作体验；建议本迭代修。
3. **P2-03** 影响强制改密的可发现性；建议与 P2-01 一起修。
4. **P2-04** 是验证基建问题；全量测试虽已绿，但不修则管理员 session/reset 接口长期无自动化覆盖，E2E 需维护 target 补丁。
5. **P3** 项按迭代排期；其中 P3-02（BCrypt 72 字节）建议至少在文档/校验上明确。

**建议的下一步顺序**：

| 顺序 | 动作 | 预估 |
|---|---|---|
| 1 | 修 P0-01（停止应用 DELETE，或改 owner 任务） | 0.5 天 |
| 2 | 修 P2-04（H2 夹具补 V29 权限），让管理员 session/reset 回归可测 | 0.5 天 |
| 3 | 修 P2-01/P2-02（会话口径 + 幂等踢线） | 1 天 |
| 4 | 修 P2-03（`/me` 返回 `mustChangePassword` + store 恢复） | 0.5 天 |
| 5 | P3-01/P3-02/P3-03/P3-04/P3-05 排期 | 1–2 天 |

---

## 附录 A：auth 接口清单（与 `docs/api.md` 对齐）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/api/auth/csrf` | 公开 | CSRF token，建立匿名会话 |
| GET | `/api/auth/captcha` | 公开 | PNG Base64，2 分钟、一次性 |
| POST | `/api/auth/login` | 公开 | 用户名密码登录；触发时带 `captchaCode` |
| GET | `/api/auth/me` | 登录 | 当前用户/角色/权限（回库重算） |
| GET | `/api/auth/menus` | 登录 | 当前用户菜单树 |
| POST | `/api/auth/logout` | 登录 | 销毁会话 |
| PUT | `/api/auth/password` | 登录 | 自助改密；成功后其它会话失效 |
| GET | `/api/auth/sessions` | 登录 | 本人在线会话 |
| DELETE | `/api/auth/sessions/{id}` | 登录 | 本人踢线 |
| GET | `/api/system/login-logs` | `system:loginlog:list` 或 `system:auditlog:list` | 登录日志分页/筛选 |
| GET | `/api/system/login-logs/export` | `system:loginlog:export` | CSV 导出 |
| GET | `/api/system/sessions` | `system:session:list` | 管理员在线会话 |
| DELETE | `/api/system/sessions/{id}` | `system:session:kick` | 管理员踢线 |

## 附录 B：最短代码定位

| 关注点 | 文件 |
|---|---|
| 登录/改密/登出/`me` | `spring/src/main/java/com/approval/auth/AuthController.java` |
| 验证码 | `spring/src/main/java/com/approval/auth/CaptchaService.java` |
| 失败计数/锁定 | `spring/src/main/java/com/approval/auth/LoginAttemptService.java`、`spring/src/main/java/com/approval/system/mapper/SysUserMapper.java` |
| 会话元数据/吊销 | `spring/src/main/java/com/approval/auth/SessionRecordService.java`、`SessionInvalidator.java`、`spring/src/main/java/com/approval/security/SessionRevocationFilter.java` |
| 安全配置 | `spring/src/main/java/com/approval/config/SecurityConfig.java` |
| 密码策略/历史 | `spring/src/main/java/com/approval/system/validation/CredentialPolicy.java`、`spring/src/main/java/com/approval/system/service/PasswordHistoryService.java` |
| 登录日志 | `spring/src/main/java/com/approval/auth/LoginLogService.java`、`controller/LoginLogController.java` |
| 前端登录/账号/路由 | `vue/src/views/LoginView.vue`、`AccountView.vue`、`vue/src/stores/auth.ts`、`vue/src/router/index.ts`、`vue/src/api/http.ts` |
| 迁移 | `V27__permission_baseline.sql`、`V28__account_security.sql`、`V29__resource_tree_seed.sql`、`V30__drop_mfa.sql`、`V31__audit_category_result_fix.sql` |
