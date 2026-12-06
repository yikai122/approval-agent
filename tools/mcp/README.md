# tools/mcp

OpenCode 使用的本地 MCP 服务器依赖，仅开发工具，不参与业务构建。

## 安装

```bash
cd tools/mcp
pnpm install
```

## 为什么用 `node` 启动

OpenCode 桌面端沙箱只放行 `node`，`npx` / `cmd` 会报 `PermissionDenied`。
因此 `.opencode/opencode.json` 里的本地 MCP 都写成：

```json
["node", "tools/mcp/node_modules/<包名>/<入口>.js"]
```

## 服务清单

| 服务 | 状态 | 说明 |
|---|---|---|
| `playwright` | 启用 | 浏览器巡检与 E2E 辅助 |
| `sequential-thinking` | 启用 | 复杂方案推演 |
| `memory` | 启用 | 知识图谱记忆，写入 `.opencode/memory.json`（已 gitignore） |
| `github` | 待登录 | 远程 `https://api.githubcopilot.com/mcp/`，OAuth |
| `mysql` | 禁用 | 连虚拟机 MySQL，只读 |
| `docker` | 禁用 | 连虚拟机 Docker，需 `DOCKER_HOST` |

## 启用 MySQL（虚拟机）

1. 在虚拟机确认 MySQL 监听地址与端口，并放行防火墙。
2. 建只读账号：

   ```sql
   CREATE USER 'mcp_ro'@'%' IDENTIFIED BY '<密码>';
   GRANT SELECT ON fastapiadmin.* TO 'mcp_ro'@'%';
   ```

3. 在启动 OpenCode 的环境中设置：

   ```powershell
   $env:MYSQL_HOST = "<VM_IP>"
   $env:MYSQL_PORT = "3306"
   $env:MYSQL_USER = "mcp_ro"
   $env:MYSQL_PASS = "<密码>"
   $env:MYSQL_DB   = "fastapiadmin"
   ```

4. 删除 `.opencode/opencode.json` 中 `mysql` 的 `"disabled": true`，保存后自动重连。

写操作已在配置中关闭：`ALLOW_INSERT/UPDATE/DELETE_OPERATION=false`。

## 启用 Docker（虚拟机）

1. 推荐用 SSH 隧道，避免把 Docker 端口暴露到网络：

   ```powershell
   ssh -L 2375:/var/run/docker.sock <user>@<VM_IP>
   $env:DOCKER_HOST = "tcp://127.0.0.1:2375"
   ```

2. 或使用 TLS 端口 2376 并配置证书，不建议直接开放无认证的 2375。
3. 删除 `.opencode/opencode.json` 中 `docker` 的 `"disabled": true`。

## GitHub 登录

在 OpenCode 中运行 `/mcps`，选择 `github` 完成 OAuth 登录。登录前状态为 `needs_auth` 属正常。
