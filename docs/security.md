# 安全基线

| 项目 | 内容 |
|---|---|
| 文档编号 | SEC-001 |
| 版本 | v2.0 |
| 状态 | 生效 |
| 真源 | 是（认证与会话语义） |
| 上游 | [architecture.md](./architecture.md)、[scope/scope-identity.md](./scope/scope-identity.md) |
| 更新触发 | 认证方式、会话策略或密码策略变化 |

> 本文只写**安全语义与约束**，不写 Nginx/frp/systemd 的具体配置。部署细节见 [deploy/README.md](../deploy/README.md)，接口契约见 [api.md](./api.md)，范围裁决见 [scope/scope-identity.md](./scope/scope-identity.md)。

## 1 原则与威胁模型

系统是内网部署的企业审批工具，公网只经 Nginx 暴露。

| 威胁 | 本项目的应对 |
|---|---|
| 撞库与暴力破解 | 图形验证码 + 失败锁定 + Nginx 限流 |
| 会话窃取 | HttpOnly / Secure / SameSite=Lax Cookie，服务端会话可吊销 |
| 越权 | RBAC + 方法级注解 + 数据范围，默认拒绝 |
| CSRF | SameSite=Lax + 写接口只收 JSON（见第 4 节） |
| 注入与信息泄露 | 参数化 SQL、统一错误码、不返回堆栈 |

取舍原则：**能用框架默认就不自研**；安全措施的成本必须与风险匹配，不为演示系统堆叠企业级机制。

## 2 认证

### 2.1 登录

- 用户名 + 密码登录；账号由管理员发放，**不做**自助注册与找回。
- 失败统一提示“用户名或密码错误”，不区分账号是否存在。
- 登录成功后建立服务端会话并更换 session id（防会话固定）。
- 登录响应返回当前用户、角色与权限。

### 2.2 验证码与失败锁定

- 同一账号连续失败 2 次后，登录必须携带图形验证码；验证码 2 分钟有效、一次性，校验失败也作废。
- 验证码先于密码校验；验证码错误不计入密码失败次数。
- 同一账号连续失败 5 次锁定 15 分钟，到期自动解锁；管理员可显式解锁。
- Nginx 对登录接口按 IP 限流（配置见 `deploy/nginx/approval-limits.conf`）。
- 需要验证码或验证码错误返回 `4002`。

### 2.3 密码

- 存储：BCrypt，`strength = 12`。
- 长度：8–128 位；允许空格与 Unicode。
- 拒绝：常见弱口令、包含用户名（忽略大小写）、全部为同一字符、首尾空白、控制字符与 U+FFFD。
- 自助改密：必须校验当前密码；成功后吊销该用户其它会话。
- 管理员重置：直接生效，**不强制**首次登录改密。
- **不做**：密码历史、强制改密、90 天周期过期。规则见 `CredentialPolicy`。

## 3 会话

### 3.1 Cookie

- Cookie 名 `APPROVAL_SESSION`；属性 `HttpOnly; Secure; SameSite=Lax`。
- 登录态是**不透明随机 token**，服务端维护会话；不使用 JWT。
- 前端不把 token 放进 `localStorage` / `sessionStorage`。

### 3.2 超时与并发

| 项 | 值 |
|---|---|
| 空闲超时 | 30 分钟 |
| 绝对上限 | 8 小时 |
| 并发会话 | 最多 5 个，超限踢最旧 |

- 绝对上限防止会话被无限续期。
- 并发以服务端 `SessionRegistry` 为准，库内 `sys_user_session` 记录可查询的元数据（登录、最近活跃、IP、UA、过期与吊销时间）。

### 3.3 吊销

以下情况让受影响会话在下一次请求返回 401：

- 用户主动登出；
- 本人在线会话页踢线；
- 自助改密；
- 用户停用/删除、角色或权限变更、部门主管变更。

### 3.4 在线会话

- 本人与管理员都可查看在线会话列表并踢线；列表只返回元数据，不暴露 Cookie 值。
- 被踢会话下一次请求返回 401。

## 4 CSRF 与跨域

### 4.1 CSRF：依赖 SameSite，不使用 token

- **关闭** Spring Security 的 CSRF token 校验，不提供 `/api/auth/csrf`。
- 依据：Cookie 为 `SameSite=Lax`，跨站 POST/PUT/DELETE 不会携带登录 Cookie。
- 追加约束：所有写接口只接受 `Content-Type: application/json`，跨站表单无法构造该请求。
- 残余风险：同主域子域被攻陷时可绕过 SameSite。本项目接受该风险，不引入 token 机制。

### 4.2 CORS

- 只允许配置中的前端源，`allowCredentials = true`，不允许 `*`。
- 生产为同主域的两个子域（`app.` 与 `api.`）：跨源但同站点，`SameSite=Lax` 有效。

## 5 权限边界

- 功能权限：RBAC，`@PreAuthorize` 按模块命名空间（`system:*`、`workflow:*`、`order:*`）校验。
- 数据权限：`ALL / DEPT / DEPT_AND_CHILD / CUSTOM / SELF`，按最宽档合并。
- 任务归属：待办与审批动作按 `assignee` 校验，不能被数据范围替代。
- 默认拒绝：新用户无角色、无权限。

## 6 接口与数据

- 统一响应 `{code, message, data}`；错误只返回错误码与可读短语，不暴露堆栈与内部规则。
- 审计最小字段：操作人、动作、类别、结果、对象类型与 ID、时间、TraceId；敏感值脱敏，不记录密码与 token。
- 登录成功/失败、登出、踢线写 `sys_login_log`。
- 文件上传（启用后）：类型白名单 + 大小上限 + 重命名存储 + 按单据鉴权。

## 7 部署安全要求

只写要求，具体配置见 [deploy/README.md](../deploy/README.md)：

- TLS 只在公网 Nginx 终止；启用 HSTS 与基础安全响应头。
- 虚拟机内服务只绑 `127.0.0.1`；PostgreSQL、Redis、Agent 不对外暴露；Agent 不进 frp。
- frp 启用 TLS 与 token；公网只开 80/443 与控制端口。
- 登录限流、请求体大小限制在 Nginx 配置。

## 8 明确不做

| 项 | 原因 |
|---|---|
| MFA / TOTP | V30 已移出范围，演示系统不做 |
| SSO / OAuth2 / LDAP | 没有外部身份源 |
| JWT / 无状态 token | 服务端会话可即时吊销，JWT 反而复杂 |
| CSRF token | SameSite=Lax + JSON 写接口已覆盖，接受同站子域残余风险 |
| 密码历史 / 强制改密 / 周期过期 | 企业内网工具，收益低于维护成本 |
| Spring Session JDBC | 单实例部署，重启掉线可接受 |
| 应用层 WAF / IP 黑名单 | Nginx 限流与防火墙已覆盖 |

## 9 变更记录

| 版本 | 变更 |
|---|---|
| v2.0 | 重构为“标准 Web 应用”基线：关闭 CSRF token、并发改为 5、去掉密码历史与强制改密；部署配置移出本文 |
| v0.2 | 初版，包含部署拓扑与 Nginx/frp 细节 |
