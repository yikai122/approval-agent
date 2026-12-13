# 系统架构

| 项目 | 内容 |
|---|---|
| 版本 | v1.0 |
| 状态 | 生效 |
| 真源 | 是（架构与部署） |
| 上游 | [module-design.md](./module-design.md) |
| 更新触发 | 工程划分、部署拓扑或数据流变化 |

## 1 系统组成

| 工程 | 技术栈 | 职责 | 部署 |
|---|---|---|---|
| `spring/` | Spring Boot 3.5、Java 17、MyBatis-Plus、Flyway | 认证、权限、单据、流程、审计；**唯一直连数据库的服务** | systemd 单进程，`approval-server.service` |
| `vue/` | Vue 3、Vite、Element Plus、Pinia | 管理前端，所有请求经 `/api` 代理到 spring | Nginx 静态托管 |
| `agent/` | Python 3.12、FastAPI | 审核推理，调用大模型，返回建议 | systemd 单进程，`approval-agent.service` |

## 2 数据流

```text
浏览器
  │  HTTPS
  ▼
Nginx（公网，app.<domain> / api.<domain>）
  │
  ├──► vue 静态资源
  └──► spring  (/api/**)
          │
          ├──► PostgreSQL 17（唯一写入口）
          └──► agent (HTTP，仅审核推理)
                  │
                  └──► 大模型服务（外部，可降级）
```

约束：

- 只有 `spring` 直连业务库；`agent` 不碰数据库。
- `agent` 只产出建议与证据，最终审批由人工任务在 `spring` 内完成。
- `agent` 不可用时，单据提交与人工审批必须照常工作（见 [ai/README.md](./ai/README.md)）。

## 3 部署拓扑

- 公网只暴露 Nginx 与 frp，业务进程在 NAT 后的虚拟机。
- 不用 Docker；进程直跑 + systemd。
- 配置：生产环境变量只放 `/etc/approval/approval.env`，仓库内只有示例。
- 数据库账号分离：`approval_owner`（迁移）、`approval_app`（运行）、`approval_ro`（排障）。

## 4 技术栈与选型

| 能力 | 选型 | 说明 |
|---|---|---|
| Web / 安全 | Spring Boot Web + Spring Security | 会话 Cookie、RBAC、方法级权限 |
| 持久化 | MyBatis-Plus + PostgreSQL + Flyway | 迁移只增不改；JSONB 由类型处理器映射 |
| 前端 | Vue 3 + Element Plus | 与 spring 的契约见 `api.md` |
| Agent | FastAPI + 大模型 API | 独立部署，HTTP 调用 |
| 可观测 | Actuator、TraceId、审计日志 | 审计是业务能力，不只是运维日志 |

## 5 模块结构

服务端按 7 个模块组织，依赖方向与资源归属见 [module-design.md](./module-design.md)：

```text
common ← platform ← identity ← workflow ← order ← integration
                        ↑
                   masterdata
```

## 6 非功能约束

- **安全**：登录凭证用 `HttpOnly; Secure; SameSite=Lax` Cookie；CSRF 依赖 SameSite + JSON 写接口，不使用 token；密码 BCrypt 12；验证码 + 失败锁定；会话空闲 30 分钟、绝对 8 小时、并发 5。
- **审计**：用户、角色、权限、单据与流程的关键变更必须留痕；审计记录只追加。
- **一致性**：单据状态与流程状态分离；跨模块写操作在同一事务内，或通过幂等回调补偿。
- **可降级**：Agent 是增强能力，超时或失败不阻断业务；降级必须可观测。
- **可迁移**：表结构只通过 Flyway 变更；模块迁移期间旧接口不得同时存在两套语义。

## 7 文档边界

- 接口契约见 [api.md](./api.md)，表结构见 [db-design.md](./db-design.md)，安全基线见 [security.md](./security.md)。
- 大模型与 Agent 的设计单独放在 [ai/](./ai/README.md)，与业务模块文档分开。
- 外部参考资料在 `docs/external/`，不入库、不作验收依据。
