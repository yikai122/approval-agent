# 安全基线（公网部署）

> 适用范围：本仓库（审批 Agent 新工程）从零搭建阶段的安全约束。
> 本文是**实现前的约定**，代码、Nginx、frp 配置都必须满足本文要求。
> 状态：草案 v0.2，已并入企业权限基线的账号安全约定；服务器规格与域名确认后定稿。

---

## 1. 部署拓扑

```text
Internet
  │ 443 / TLS
  ▼
公网服务器（Ubuntu/Debian，仅 Nginx + frps）
  ├─ app.<domain>  → 127.0.0.1:18080 ─┐
  └─ api.<domain>  → 127.0.0.1:18081 ─┤
                                       │ frp 隧道（TLS + token）
                                       ▼
虚拟机（frpc，仅主动出站）
  ├─ 前端静态文件      127.0.0.1:5173 或 Nginx
  ├─ Spring Boot API   127.0.0.1:8080
  ├─ Python Agent      127.0.0.1:8000   ← 不暴露，只由 Java 调用
  ├─ PostgreSQL        127.0.0.1:5432
  └─ Redis             127.0.0.1:6379
```

**硬性约束**

| 约束 | 说明 |
|---|---|
| 公网只开 80/443（+ frps 控制端口） | 其余端口一律不进防火墙白名单 |
| frps 的 `proxyBindAddr` 绑 `127.0.0.1` | 代理端口只给本机 Nginx 用，不直接对外 |
| 虚拟机内所有服务只绑 `127.0.0.1` | PG/Redis/Agent/Java 都不监听 `0.0.0.0` |
| Agent 永不进 frp | 只能被 Java 通过内网回环调用 |
| TLS 只在公网 Nginx 终止 | 虚拟机内部回环明文可接受；frp 隧道本身另有 TLS |

---

## 2. 域名与跨域：先把概念理清

你问的「框架不是自带 CORS 解决跨域吗」，答案分两层：

### 2.1 CORS 与 Cookie 是两件不同的事

| | CORS | Cookie SameSite |
|---|---|---|
| 管什么 | 浏览器**能不能读**跨源响应 | 浏览器**要不要带** Cookie |
| 谁决定 | 服务端响应头 | Cookie 属性 + 站点关系 |
| 能不能互相替代 | 不能 | 不能 |

- CORS 放开 ≠ 允许带 Cookie。带 Cookie 必须 `Access-Control-Allow-Credentials: true` **且** `Access-Control-Allow-Origin` 是精确源，不能是 `*`。
- Cookie 能不能带，看的是 **SameSite**，不是 CORS。`SameSite=None` 必须同时 `Secure`。

### 2.2 关键事实：端口不影响 SameSite，也不影响 Cookie 作用域

- **SameSite 看的是「站点」（eTLD+1），不是端口，也不是源。**
  - `http://localhost:5173` 与 `http://localhost:8080` → **同站点**，`SameSite=Lax` 完全够用。
  - `https://app.example.com` 与 `https://api.example.com` → **同站点**（同属 `example.com`），`SameSite=Lax` 同样够用。
  - `https://app.foo.com` 与 `https://api.bar.com` → 跨站点，必须 `SameSite=None`。
- **Cookie 不区分端口**：`:8080` 下的 Cookie，浏览器在 `:5173` 上也会带上。所以本地前后端分端口开发，登录态天然共享，不需要任何特殊配置。
- **CORS 区分端口**：不同端口 = 不同源，所以 `:5173` 请求 `:8080` 仍然需要 CORS 配置。

### 2.3 本项目采用的方案

采用**同一主域下的两个子域**：

```
前端  https://app.example.com
API   https://api.example.com
```

理由：跨源（需要 CORS），但不跨站点（Cookie 可用 `SameSite=Lax`），安全性与维护成本最优。

**已确认：前端与后端都经公网 Nginx 反代，不允许浏览器绕过 Nginx 直连后端端口。**

```text
Nginx (443)
  ├─ app.<domain>/  → 127.0.0.1:18080 → frp → 虚拟机 前端
  └─ api.<domain>/  → 127.0.0.1:18081 → frp → 虚拟机 Spring Boot 8080
```

浏览器视角仍然是「前端直接请求 `https://api.<domain>`」，只是中间多一跳 Nginx。

**为什么不让后端直连暴露**（评审记录）：

| 能力 | 经 Nginx | 绕开 Nginx |
|---|---|---|
| TLS 证书与续期 | certbot 自动续期 | 证书装虚拟机 + keystore + 重启 |
| HSTS / CSP / 安全头 | 统一配置 | 应用自写 filter |
| 登录限流 | `limit_req` | 应用层实现 |
| 请求体大小限制 | `client_max_body_size` | 应用配置 |
| 客户端真实 IP | `X-Forwarded-For` 可信 | **frp TCP 不透传源 IP，只能看到 127.0.0.1** |
| 攻击面 | 只暴露 443 | 后端端口与版本直接对外 |

真实 IP 丢失会同时废掉「按 IP 限流」和「审计记录来源 IP」，恢复需要 PROXY protocol + Tomcat 解析，链路更脆，不值得。

> 备选（更简单）：公网只暴露**一个**域名，Nginx 按路径分流（`/` → 前端，`/api` → 后端）。
> 这样变成同源，**CORS 与 CSRF token 全部可以省掉**，只靠 SameSite=Lax 防 CSRF。
> 若后续觉得配置繁琐，改这个方案只需改 Nginx，不改代码。

---

## 3. 认证与会话

### 3.1 方案

Spring Security + **服务端 Session**（不引入 JWT）。

- 当前实现：Spring Security 服务端会话 + `SessionRegistry`；会话元数据写 `sys_user_session`（IP、UA、登录/过期/吊销时间）。
- 目标（V28）：Spring Session JDBC 持久化，多实例或重启不掉线；当前**未引入**。
- 单实例也维护同一份元数据，避免“在线会话”列表失真。
- 登录态 = `APPROVAL_SESSION` Cookie（不使用默认 `JSESSIONID`），`HttpOnly; Secure; SameSite=Lax`。

### 3.2 必配项

```yaml
server:
  forward-headers-strategy: framework   # 信任 X-Forwarded-Proto，否则 Secure Cookie 失效
  servlet:
    session:
      timeout: 30m                       # 空闲超时
      cookie:
        http-only: true
        secure: true
        same-site: lax
        name: APPROVAL_SESSION
```

```java
http
  .sessionManagement(s -> s
      .sessionFixation(f -> f.changeSessionId())   // 登录后换 session id
      .maximumSessions(2)                          // 并发会话上限
      .maxSessionsPreventsLogin(false)             // 超限时踢掉最旧的
  )
  .logout(l -> l
      .logoutUrl("/api/auth/logout")
      .deleteCookies("APPROVAL_SESSION")
      .invalidateHttpSession(true)
  );
```

另外必须再加一道**绝对时长上限**（如 8 小时），由定时任务或 `SessionRegistry` 校验，避免会话被无限续期。

### 3.2.1 在线会话管理

- `GET /api/auth/sessions` 列出本人会话（登录时间、最近活跃、IP、UA），只返回对外的随机 `id`，**不暴露会话 Cookie 的值**。
- `DELETE /api/auth/sessions/{id}` 将该会话标记过期；`SessionRevocationFilter` 在其下一次请求时清空上下文并返回 401。
- 会话元数据落 `sys_user_session`：登录写入，登出/踢线/改密/角色权限变更写 `revoked_time`；过滤器在下一次请求校验并返回 401。
- 多实例部署时，Spring Session 与 `sys_user_session` 共同保证会话不依赖单机内存。

### 3.2.2 图形验证码

- 同一会话或同一账号累计失败 2 次后，登录必须携带验证码。
- 验证码存 Session、2 分钟有效、一次性（无论成败都作废），避免被反复试探。
- 验证码先于密码校验，且校验失败**不计入密码失败次数**，避免用验证码错误把账号锁死。
- 渲染依赖系统字体与 HarfBuzz：`fonts-dejavu-core`、`libharfbuzz0b`、`libfreetype6`。

### 3.3 CSRF

`SameSite=Lax` 已经挡住绝大多数跨站提交，但仍保留 CSRF token（同站子域被攻陷时是最后一道防线）。

- 分域方案下，前端读不到 `api` 域的 Cookie，所以**不用 Cookie 存 token**。
- 提供 `GET /api/auth/csrf` 返回 token，前端存**内存**（不放 localStorage），请求头带 `X-XSRF-TOKEN`。
- 服务端用 `CookieCsrfTokenRepository.withHttpOnlyFalse()` 之外的自定义仓库，或直接用 `CsrfTokenRequestAttributeHandler` + 内存 token；关键是**token 不落 Cookie**。
- 需要实现 `SpaCsrfTokenRequestHandler`（Spring Security 6 官方方案），否则 BREACH 防护会导致每次请求 token 变化、前端校验失败。

### 3.4 密码与凭据

- 存储：BCrypt，`strength = 12`（Argon2 亦可，二选一，不要两套并存）。
- 长度与字符：12–128 位；允许空格与 Unicode；**不强制**大小写、数字、符号组合。
- 拒绝规则：常见弱口令、包含用户名（忽略大小写）、全部为同一字符、首尾空白、控制字符、U+FFFD。
- 用户名：3–32 位，仅字母、数字、下划线、点、中划线。
- 昵称：去首尾空白，1–32 字符，允许中英文，拒绝控制字符与 U+FFFD。
- 自助改密：`PUT /api/auth/password`，必须校验当前密码；管理员重置走 `PUT /api/system/users/{id}/password`。
- 密码历史：`sys_password_history` 保留最近 5 次 BCrypt 哈希，新密码命中历史则拒绝；只追加，不保存明文。
- 强制改密：管理员重置后置 `must_change_password = true`，首次登录只能改密或登出；改密成功后清标记并吊销其它会话。
- 周期过期：默认不做（遵循 NIST SP 800-63B）；需要合规时再以配置开启 90 天过期。
- 失败处理：同一账号连续 5 次失败锁定 15 分钟；失败 2 次后要求图形验证码；错误提示统一为「用户名或密码错误」，不区分账号是否存在。
- 限流：Nginx 按 IP 限流 + 应用层按账号计数，两层都要。

规则来源：OWASP ASVS 2.1、NIST SP 800-63B；规则集只有 6 条，暂不引入 passay，需要组合配置或多语言错误信息时再评估。

> 状态：密码历史、自助改密、强制改密已落地（V27/V28）；MFA 已由 V30 移出范围。

### 3.5 双因素认证（已移出范围）

- 本项目定位为审批工作流演示，**不提供 TOTP / MFA**：登录只做用户名 + 密码 + 会话 + 限流/锁定。
- 原 TOTP 相关表、列与 `system:user:reset-mfa` 权限码已由 V30 迁移移除；代码中的 MFA 入口已删除。
- 生产化部署若需要 MFA，应作为独立变更重新评估（优先 passkey/SSO，而不是恢复旧实现）。

### 3.6 登录日志

- 每次密码登录写 `sys_login_log`：成功/失败、账号、用户 ID（可空）、IP、UA、原因、时间。
- 失败原因只写可读短语，不写密码、token、Cookie。
- 保留策略：目标为认证类 180 天、操作类 365 天，由定时任务清理（见 [scope-platform.md](./scope/scope-platform.md) 3.4）；当前**未实现**，测试与排障需要重置时由 owner/DBA 执行 `deploy/reset-audit-data.sql` 全量清空重建。

### 3.7 权限变更与会话失效

- 用户状态、角色状态、角色权限、用户角色、部门主管变更后，受影响用户的会话必须立即失效（下一次请求 401）。
- 变更方在事务提交后触发吊销，写 `sys_user_session.revoked_time`；避免“库里停了、会话还在”。
- 管理员踢线、改密同样吊销目标用户的相关会话（当前会话按场景保留或一并失效）。

---

## 4. Nginx（公网服务器）

### 4.1 TLS 与安全响应头

```nginx
# 只允许 TLS 1.2/1.3，禁用弱套件
ssl_protocols TLSv1.2 TLSv1.3;
ssl_prefer_server_ciphers off;
ssl_session_cache shared:SSL:10m;
ssl_session_timeout 1d;
ssl_session_tickets off;

add_header Strict-Transport-Security "max-age=31536000; includeSubDomains" always;
add_header X-Content-Type-Options "nosniff" always;
add_header X-Frame-Options "DENY" always;
add_header Referrer-Policy "strict-origin-when-cross-origin" always;
add_header Content-Security-Policy "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self' https://api.example.com; frame-ancestors 'none'; base-uri 'self'; form-action 'self'" always;
```

- HTTP 80 只做 301 跳 HTTPS（`/.well-known/acme-challenge/` 除外）。
- `server_tokens off;`
- 不返回 `Server` 版本号。

### 4.2 反代与转发头

```nginx
proxy_set_header Host              $host;
proxy_set_header X-Real-IP         $remote_addr;
proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
proxy_set_header X-Forwarded-Proto $scheme;
proxy_set_header X-Forwarded-Host  $host;
proxy_http_version 1.1;
proxy_read_timeout 60s;
client_max_body_size 10m;
```

> `X-Forwarded-For` 只有在应用能确认「直连来源是 127.0.0.1」时才可信。Spring Boot 默认信任所有代理，公网部署下必须限制 `server.tomcat.remoteip.internal-proxies=127.0.0.1/32`。

### 4.3 登录限流

```nginx
limit_req_zone $binary_remote_addr zone=login:10m rate=10r/m;
limit_req_zone $binary_remote_addr zone=api:10m   rate=30r/s;

location = /api/auth/login {
    limit_req zone=login burst=5 nodelay;
    proxy_pass http://127.0.0.1:18081;
}
```

---

## 5. frp 加固

### 5.1 frps（公网服务器）

```toml
bindAddr = "0.0.0.0"
bindPort = 7443                    # 改掉默认 7000
proxyBindAddr = "127.0.0.1"        # 关键：代理端口只绑回环，交给 Nginx

auth.method = "token"
auth.token = "<64 位随机串，只放服务端配置>"

transport.tls.force = true         # 拒绝明文客户端
transport.maxPoolCount = 5

allowPorts = [
  { single = 18080 },
  { single = 18081 }
]

# dashboard 关闭；若要开，webServer.addr = "127.0.0.1"
```

- 防火墙只放行 22（限源 IP）、80、443、7443。
- 7443 若能确认虚拟机出口 IP 固定，就只对该 IP 放行。
- frps 用 systemd 托管，`Restart=always`。

### 5.2 frpc（虚拟机）

```toml
serverAddr = "<公网 IP 或域名>"
serverPort = 7443
auth.method = "token"
auth.token = "<同 frps>"
transport.tls.enable = true
transport.tls.trustedCaFile = "ca.crt"   # 或用 useSystemCa = true

[[proxies]]
name = "web"
type = "tcp"
localIP = "127.0.0.1"
localPort = 5173
remotePort = 18080

[[proxies]]
name = "api"
type = "tcp"
localIP = "127.0.0.1"
localPort = 8080
remotePort = 18081
```

- 只映射前端与 API 两个端口。
- PG、Redis、Agent **绝不出现**在 frpc 配置里。
- frpc 崩溃 → 整站不可用，必须 systemd 自启 + 健康检查。

---

## 6. 应用侧安全

| 项 | 要求 |
|---|---|
| CORS | 精确白名单 `https://app.example.com` + `allowCredentials(true)`；禁止 `*`；只放行必要方法与头 |
| 异常 | 全局 `@RestControllerAdvice`，对外只返回错误码 + 脱敏消息，绝不返回堆栈/SQL |
| 校验 | 所有入参 `@Valid`；分页参数上限；字符串长度上限 |
| SQL | MyBatis-Plus 参数绑定，禁止字符串拼接 |
| Actuator | 生产只暴露 `health`；`/actuator/**` 在 Nginx 层直接 `deny all` |
| OpenAPI | 生产关闭 `springdoc`，或加登录鉴权 |
| 文件上传 | 类型白名单 + 大小限制 + 重命名存储 + 不放在 Web 根目录 |
| 日志 | 不记录密码、token、Cookie；手机号/邮箱脱敏 |
| 依赖 | 定期 `mvn versions:display-dependency-updates` + OWASP dependency-check |
| 审计 | 登录成功/失败、登出、用户与角色变更，全部落库；查询需 `system:auditlog:list`，应用账号对 `sys_audit_log` 无 `UPDATE/DELETE` |

### 审计表最小字段

```sql
create table sys_audit_log (
  id           bigserial primary key,
  category     varchar(16)  not null default 'OPER', -- AUTH / OPER
  event_type   varchar(64)  not null,   -- LOGIN_SUCCESS / LOGIN_FAILED / ROLE_GRANTED ...
  actor_id     bigint,
  actor_name   varchar(64),
  target_type  varchar(64),
  target_id    varchar(64),
  ip           inet,
  user_agent   varchar(256),
  result       varchar(16)  not null,   -- SUCCESS / FAILED / SKIPPED
  detail       text,                    -- 错误原因、备注
  extra        jsonb,                   -- {"before":{...},"after":{...}}
  created_at   timestamptz  not null default now()
);
```

---

## 7. 数据层

- PostgreSQL：`listen_addresses = '127.0.0.1'`，`password_encryption = scram-sha-256`。
  本地开发需要从 Windows 直连时，额外监听内网 IP，并在 `pg_hba.conf` 中**只放行开发库/开发账号到内网网段**；
  生产库 `approval` 仍然只允许 `127.0.0.1`，且虚拟机在 NAT 后，5432 不对公网暴露。
- 账号分离：`approval_owner` 只用于 Flyway 迁移（DDL），`approval_app` 只有 `SELECT/INSERT/UPDATE/DELETE`，
  没有建表/删表权限；`approval_ro` 仅 `SELECT`，供排障与报表使用；`ALTER DEFAULT PRIVILEGES`
  保证新表自动授权。旧账号 `approval` 已删除。
- 凭据只放 `/etc/approval/approval.env`（600 root），不写进仓库、不写进 txt 台账；本地台账仅存私钥目录。
- 应用账号只授予业务库 `CONNECT/USAGE/SELECT,INSERT,UPDATE,DELETE`，**不给 DDL**；Flyway 用独立迁移账号。
- Redis：`bind 127.0.0.1`，`protected-mode yes`，`requirepass` 强随机，禁用 `FLUSHALL/CONFIG` 等危险命令。
- 备份：每日 `pg_dump`，异地保存，加密；每季度做一次恢复演练。
- 迁移：Flyway 版本化，禁止生产手工改表。

---

## 8. 运维

- SSH：仅密钥登录，禁 root 密码登录，`PermitRootLogin no`。
- 防火墙：`ufw` 默认 deny incoming，仅放行既定端口；`fail2ban` 监控 SSH 与 Nginx 登录失败。
- 更新：安全补丁 30 天内；JDK/Spring Boot 跟随小版本升级。
- 时间同步：`chrony` 必须运行（TLS、日志关联都依赖）。
- 密钥管理：所有密钥走环境变量或 systemd `EnvironmentFile`（`chmod 600`），不写进仓库。
- systemd 加固模板：

```ini
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true
ReadWritePaths=/var/lib/approval
```

---

## 9. 上线前检查清单

- [ ] 域名已备案/解析，证书自动续期（certbot）可用
- [ ] HTTP 全量 301 到 HTTPS，HSTS 生效
- [ ] frps 已改默认端口、token 强随机、`transport.tls.force = true`
- [ ] 公网 `nmap` 扫描：只有 22/80/443/7443 开放
- [ ] PG/Redis/Agent 从公网不可达（`nc` 验证超时）
- [ ] Secure / HttpOnly / SameSite 三个 Cookie 属性实测正确
- [ ] 跨站伪造请求被 CSRF 拦截
- [ ] 登录失败 5 次锁定生效，限流生效
- [ ] 登录限流、失败锁定与验证码生效
- [ ] 会话空闲/绝对超时与并发上限生效
- [ ] 越权测试：普通用户访问 `/api/system/users` 返回 403
- [ ] 异常响应不含堆栈、SQL、类名
- [ ] 审计日志能查到登录与角色变更
- [ ] 备份可恢复（实际演练过一次）
- [ ] 依赖漏洞扫描无 High/Critical

---

## 10. 待确认

| 项 | 现状 |
|---|---|
| 服务器规格（CPU/内存/磁盘/系统版本） | 你发的截图我这边没解析到，需要文字补充 |
| 公网域名 | 未定，文档用 `example.com` 占位 |
| frps 版本与现有配置 | 未知，需确认是否已启用 TLS/token |
| 虚拟机 OS 版本 | 待确认（公网侧已定 Ubuntu/Debian） |
| 是否需要多实例（决定是否上 Spring Session + Redis） | 单实例暂定 |

已确认项：

- 公网入口：`app.<domain>` + `api.<domain>`，两者都经公网 Nginx 反代（见 2.3）。
- 认证：Spring Security Session + HttpOnly Cookie。
- 管理员认证：用户名 + 密码 + 会话 + 限流/锁定（MFA 已移出范围）。
- 公网侧 OS：Ubuntu / Debian。
