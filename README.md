# 审批 Agent

企业审批审核 Agent。**三个独立项目**，各自有独立的构建、依赖和部署单元：

```text
approval-agent/
├── spring/    Java 主服务：认证、用户/角色、业务数据读写（唯一写业务库的服务）
├── vue/       管理前端：Vue3 + Vite + Element Plus
└── agent/     Agent 服务：Python + FastAPI，负责审核推理
```

数据流：浏览器 → `vue` → `spring`；`spring` 在需要审核时调用 `agent`，审核结论回写 `spring`。
**只有 spring 直连 PostgreSQL**，agent 不直接写业务库。

## 当前进度

已完成：登录、会话、CSRF、用户/角色/权限 CRUD、审计日志、部署配置。
未开始：审批业务模型、审批流、Agent 推理。

## 快速开始

### spring（后端）

本地开发在 Windows 上直接跑，数据库连虚拟机上的 `approval_dev`（内网 IP 直连，不需要 SSH 隧道，也不需要本机装 PostgreSQL）。

```powershell
# 一次性：在虚拟机上建本地开发库
scp scripts/create-dev-db.sh local-vm:/tmp/
ssh local-vm "sudo bash /tmp/create-dev-db.sh"     # 需要 sudo 密码

# 日常：直接启动
pwsh -File scripts\dev.ps1
```

等价的手工命令：

```powershell
cd spring
mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
```

- 地址 `http://127.0.0.1:8080`
- 数据库 `jdbc:postgresql://192.168.109.100:5432/approval_dev`，账号密码见 `application-dev.yml`
- 初始管理员 `admin / DevAdmin@12345`（仅 dev 配置）
- 首次启动自动执行 Flyway；`mvn test` 用 H2，不碰任何数据库

dev 的相关配置全部在 `spring/src/main/resources/application-dev.yml`，**不需要设置任何环境变量**。
生产配置仍然只放虚拟机 `/etc/approval/approval.env`，两者互不影响。

### vue（前端）

```bash
cd vue
pnpm install
pnpm dev                      # http://localhost:5173，/api 代理到 127.0.0.1:8080
pnpm build                    # 类型检查 + 打包到 dist/
```

### agent（Agent 服务）

```bash
cd agent
uv sync
uv run uvicorn app.main:app --reload --port 8000
uv run pytest
```

- `GET /healthz` 存活探针
- `GET /readyz` 就绪探针（检查能否连通 spring）

## 部署

见 `deploy/README.md`。要点：

- 公网只跑 Nginx + frp，业务进程在 NAT 后的虚拟机
- 公网入口 `app.<domain>`（前端）与 `api.<domain>`（后端），都经公网 Nginx 反代
- 进程直跑 + systemd，不用 Docker
- 安全基线见 `docs/security.md`，接口清单见 `docs/api.md`
- 企业权限基线见 `docs/design/permission.md`，表结构见 `docs/db-design.md`
- 外部参考（SRS、HLD、DBDD 等）见 `docs/external/README.md`，仅作背景，不是契约

## 约定

- 前端不存 token，登录态由 `HttpOnly; Secure; SameSite=Lax` Cookie 承载
- 写请求必须带 `X-XSRF-TOKEN`（值来自 `GET /api/auth/csrf`，只存内存）
- 密码 BCrypt strength 12；连续 5 次失败锁定 15 分钟；失败 2 次后要求图形验证码
- 会话空闲 30 分钟、绝对上限 8 小时、并发最多 2
- 「账号安全」页可查看在线会话并踢下线，被踢会话下一次请求返回 401
- 用户/角色/权限的增删改全部写审计日志

## 历史

旧版工程（Python + Vue 的管理后台原型）已归档到 `D:\WorkSpace\归档\approval-agent`，其外部参考文档已迁入 `docs/external/`。
