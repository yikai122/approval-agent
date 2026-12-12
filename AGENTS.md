# AGENTS.md

审批审核 Agent。三个独立工程，各自构建、各自部署：

```text
spring/   Java 主服务（Spring Boot 3.5 + Java 17 + MyBatis-Plus + Flyway）
vue/      管理前端（Vue 3 + Vite + Element Plus + Pinia）
agent/    Agent 服务（Python 3.12 + FastAPI），负责审核推理
```

## 启动

```bash
# 后端（本地开发，连虚拟机 approval_dev 库，无需环境变量）
cd spring && mvn spring-boot:run "-Dspring-boot.run.profiles=dev"

# 前端（/api 代理到 127.0.0.1:8080）
cd vue && pnpm dev

# Agent
cd agent && uv run uvicorn app.main:app --reload --port 8000
```

## 验证（改完必须执行）

```bash
cd spring && mvn test        # 27 个用例，必须全绿
cd vue && pnpm build         # vue-tsc 类型检查 + 打包
cd agent && uv run pytest
```

没有跑通验证就不要声称完成。

## 数据流与边界

- **只有 spring 直连数据库**；agent 通过 HTTP 调用 spring，不碰业务库。
- 前端只调 spring；不允许前端直连数据库或第三方服务代写业务数据。
- 认证与授权在 `spring/auth`、`spring/config/SecurityConfig`；业务数据读写只在 `spring/system`。
- 外部参考文档在 `docs/external/`，只作背景。接口契约以 `docs/api.md` 与代码为准，安全基线以 `docs/security.md` 为准，表结构规范以 `docs/external/dbdd.md` 第 2 章与已执行的 Flyway 迁移为准。

## 硬约束

- 登录凭证用 `HttpOnly; Secure; SameSite=Lax` Cookie，**禁止**把 token 放进 `localStorage` / `sessionStorage`。
- 写请求必须带 `X-XSRF-TOKEN`；token 来自 `GET /api/auth/csrf`，只存内存。
- 接口统一返回 `{code, message, data}`，`code=0` 表示成功；`4002` 表示需要图形验证码。
- 密码 BCrypt strength 12；失败 2 次要求验证码，失败 5 次锁定 15 分钟。
- 会话：空闲 30 分钟、绝对 8 小时、并发最多 2 个；踢线后下一次请求必须 401。
- 不提交任何密钥、凭据、`.env`、私钥；生产配置只在虚拟机 `/etc/approval/approval.env`。

## 数据库

| 账号 | 用途 | 权限 |
|---|---|---|
| `approval_owner` | 仅 Flyway 迁移 | schema 属主、DDL |
| `approval_app` | 应用运行时 | SELECT/INSERT/UPDATE/DELETE，**无 DDL** |
| `approval_ro` | 排障/报表 | 仅 SELECT |
| `approval_dev` | 本地开发库 | 开发库属主 |

- 迁移文件在 `spring/src/main/resources/db/migration`，**只增不改**：已发布的 `V1__init.sql` 不得修改。
- 新表自动授权依赖 `ALTER DEFAULT PRIVILEGES`，建表必须通过 Flyway，不要手工 `CREATE TABLE`。

## 部署

- 不做 Docker。进程直跑 + systemd，公网只跑 Nginx + frp。
- 部署与运维见 `deploy/README.md`；接口契约见 `docs/api.md`；安全基线见 `docs/security.md`。

## 代码约定

- 文档、注释、提交信息用中文。
- Java 源文件必须 UTF-8；不要用 PowerShell 的 `Get-Content | Set-Content` 改源码（会破坏编码）。
- 前端表格在窄窗口下按 `useViewportWidth` 隐藏次要列，不要恢复成横向滚动 + 固定列遮挡。
- 新增依赖前说明用途与影响面；Spring Boot 大版本升级单独评估。

## 提交

- 修改后跑完验证再提交，一次提交只做一件事。
- 提交信息：首行一句话概括，正文列要点。
- 远端 `origin`，当前开发分支 `spring`。
