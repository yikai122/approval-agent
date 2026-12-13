# 部署说明（不做 Docker）

## 0.2 数据库账号（最小权限）

| 账号 | 用途 | 权限 | 使用位置 |
|---|---|---|---|
| `approval_owner` | 仅 Flyway 迁移 | schema 属主、DDL | `DB_MIGRATOR_USERNAME/PASSWORD` |
| `approval_app` | 应用运行时 | `SELECT/INSERT/UPDATE/DELETE` + 序列，**无 DDL** | `DB_USERNAME/PASSWORD` |
| `approval_ro` | 排障/报表 | 仅 `SELECT` | 人工用，IDEA 走 SSH 隧道 |
| `approval_dev` | 本地开发库 | `approval_dev` 库属主 | `application-dev.yml` |

> 旧账号 `approval` 已于 2026-12-12 删除。

- Spring 侧通过 `spring.flyway.user/password` 与数据源分开；未配置时回落到业务账号，方便本地开发。
- 已配置 `ALTER DEFAULT PRIVILEGES`，Flyway 新建的表会自动授权给 `approval_app`。
- 真实密码只放 `/etc/approval/approval.env`（600 root）；本机台账在私钥目录，**不入库**。
- 轮换周期 90 天，或人员变动时立即轮换：改密码 → 更新 env → 重启服务。

## 0.1 本地开发直连（Windows → 虚拟机 PostgreSQL）

本地 Spring 直接连虚拟机的 `approval_dev` 库，生产库不受影响：

| 项 | 配置 |
|---|---|
| 监听 | `listen_addresses = 'localhost,192.168.109.100'` |
| 放行 | `pg_hba.conf` 仅 `host approval_dev approval_dev 192.168.109.0/24 scram-sha-256` |
| 生产库 | `approval` 库/账号仍然只允许 `127.0.0.1`，内网连不上 |
| 公网 | 虚拟机在 NAT 后，5432 不可从公网访问 |

建库脚本：`scripts/create-dev-db.sh`；建表由 Spring 启动时的 Flyway 自动完成。

> 如果以后把虚拟机改成桥接或暴露到公网，必须先收回这条 pg_hba 规则。

## 0. 当前实测环境（2026-12-12）

| 项 | 值 |
|---|---|
| 主机 | `192.168.109.100` / `fastbee-node1`，Ubuntu 24.04.5，2 vCPU / 3.8 GiB |
| Java | OpenJDK 17.0.21.1（`/usr/bin/java`） |
| PostgreSQL | 17.12（PGDG 源，集群 `17/main`；生产库仅 `127.0.0.1`，开发库额外监听内网 IP） |
| Redis | 7.0.15（仅监听 `127.0.0.1` 与 `::1`，带 `requirepass`） |
| 后端 | `/opt/approval/approval-server.jar`，systemd 单元 `approval-server`，日志 `/var/log/approval/server.log` |
| 环境变量 | `/etc/approval/approval.env`（600，root） |

> PGDG 官方源（Fastly CDN）从该网络只有 ~20 KB/s，17 MB 的包要 15 分钟以上；
> 换成 `mirrors.aliyun.com/postgresql/repos/apt` 后约 2 MB/s。仓库内 `pgdg` 源已指向阿里云镜像。

> 当前 `SESSION_COOKIE_SECURE=false`，因为还在用 `http://127.0.0.1:8080` 直连验证；
> **接上公网 HTTPS 之前必须改回 `true`**，否则 Cookie 会被浏览器当作明文传输。

> 图形验证码用 Java2D 渲染，运行环境需要：
> `fonts-dejavu-core`（提供字体）与 `libharfbuzz0b`、`libfreetype6`（字体引擎）。
> Ubuntu 最小安装默认没有，已在部署脚本中补装；systemd 单元里设置了
> `XDG_CACHE_HOME=/tmp` 给 fontconfig 一个可写缓存目录，否则日志会持续刷
> `Fontconfig error: No writable cache directories`。



拓扑：

```text
浏览器
 ├─ https://app.<domain>  → 公网 Nginx ─┐
 └─ https://api.<domain>  → 公网 Nginx ─┤
                                        │ frps:7443（TLS + token）
                                        ▼
                              虚拟机 frpc（只出站）
                                ├─ 前端 127.0.0.1:5173（Nginx 静态）
                                ├─ 后端 127.0.0.1:8080（jar）
                                ├─ PostgreSQL 127.0.0.1:5432
                                └─ Redis 127.0.0.1:6379
```

## 1. 构建（在本机，不要在 3.8G 的虚拟机上跑 Maven）

```bash
cd spring && mvn -DskipTests package
cd vue && pnpm build
```

产物：

- `spring/target/approval-server-0.1.0-SNAPSHOT.jar`
- `vue/dist/`

## 2. 上传到虚拟机

```bash
ssh local-vm "sudo mkdir -p /opt/approval /etc/approval /var/log/approval /var/www/approval-ui"
scp spring/target/approval-server-0.1.0-SNAPSHOT.jar local-vm:/tmp/approval-server.jar
scp -r vue/dist/* local-vm:/tmp/approval-ui/
scp deploy/systemd/approval-server.service local-vm:/tmp/
```

```bash
ssh local-vm
sudo mv /tmp/approval-server.jar /opt/approval/approval-server.jar
sudo cp -r /tmp/approval-ui/* /var/www/approval-ui/
sudo chown -R fastbee:fastbee /opt/approval /var/log/approval
sudo chown -R www-data:www-data /var/www/approval-ui
```

## 3. 环境变量

```bash
sudo cp deploy/systemd/approval.env.example /etc/approval/approval.env
sudo nano /etc/approval/approval.env     # 填数据库密码、CORS 域名
sudo chmod 600 /etc/approval/approval.env
sudo chown root:root /etc/approval/approval.env
```

生成 MFA 密钥：`openssl rand -base64 32`

## 4. 后端 systemd

```bash
sudo cp deploy/systemd/approval-server.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now approval-server
sudo systemctl status approval-server
sudo tail -f /var/log/approval/server.log
```

首次启动会打印随机管理员密码，登录后立即修改。

## 4.1 Agent 服务 systemd

Agent 只监听回环，不对外暴露；由 spring 通过 `127.0.0.1:8000` 调用。

```bash
# 本机构建产物上传（.venv 不传，在虚拟机重建）
rsync -a --exclude .venv --exclude .pytest_cache agent/ local-vm:/tmp/approval-agent/

ssh local-vm '
  sudo install -d -o fastbee -g fastbee /opt/approval-agent /var/log/approval-agent
  sudo install -d -m 750 /etc/approval-agent
  sudo rsync -a /tmp/approval-agent/ /opt/approval-agent/
  cd /opt/approval-agent && /usr/bin/uv sync --frozen --no-dev
'
```

```bash
sudo cp deploy/systemd/approval-agent.service /etc/systemd/system/
sudo cp agent/.env.example /tmp/agent.env.example
sudo install -m 640 -o root -g root /tmp/agent.env.example /etc/approval-agent/agent.env
sudo systemctl daemon-reload
sudo systemctl enable --now approval-agent
curl -s http://127.0.0.1:8000/healthz
```

> 虚拟机上跑 `uv sync` 需要先装 uv；
> 如果不想在虚拟机上构建，可把 `.venv` 一起打包上传，或在本地 `uv export` 出 requirements 后安装。


## 5. 虚拟机内前端

虚拟机上装 Nginx，只监听回环，给 frpc 用：

```nginx
server {
    listen 127.0.0.1:5173;
    root /var/www/approval-ui;
    index index.html;
    location / { try_files $uri $uri/ /index.html; }
}
```

## 6. frp

公网服务器：

```bash
sudo cp deploy/frp/frps.toml /etc/frp/frps.toml
sudo systemctl enable --now frps
sudo ss -lntp | grep 7443
```

虚拟机：

```bash
sudo cp deploy/frp/frpc.toml /etc/frp/frpc.toml
sudo systemctl enable --now frpc
sudo systemctl status frpc
```

验证：公网服务器上 `curl -I http://127.0.0.1:18081/actuator/health` 应能连通。

## 7. 公网 Nginx + 证书

```bash
sudo cp deploy/nginx/approval-limits.conf /etc/nginx/conf.d/
sudo cp deploy/nginx/snippets/* /etc/nginx/snippets/
sudo cp deploy/nginx/app.example.com.conf /etc/nginx/sites-available/
sudo cp deploy/nginx/api.example.com.conf /etc/nginx/sites-available/
sudo ln -s /etc/nginx/sites-available/app.example.com.conf /etc/nginx/sites-enabled/
sudo ln -s /etc/nginx/sites-available/api.example.com.conf /etc/nginx/sites-enabled/
```

先把 `example.com` 全部替换成真实域名，再签证书：

```bash
sudo certbot --nginx -d app.example.com -d api.example.com
sudo nginx -t && sudo systemctl reload nginx
```

## 8. 上线前验证

```bash
# 公网扫描，只应有 22/80/443/7443
sudo nmap -Pn -p- --min-rate 1000 <公网IP>

# 数据库与 Redis 不应从公网可达
nc -zv <公网IP> 5432   # 应超时
nc -zv <公网IP> 6379   # 应超时

# Cookie 属性
curl -sI https://api.example.com/api/auth/csrf | grep -i set-cookie
```

浏览器检查：

- 登录成功后 Cookie 是 `HttpOnly; Secure; SameSite=Lax`
- 开发者工具里 `document.cookie` 读不到会话
- 普通用户访问用户管理接口返回 403
- 连续输错 5 次密码后账号被锁定 15 分钟

## 9. 演示环境重置

适用：开发库或演示库需要回到干净状态（角色、权限、部门、节点库、内置流程全部按最新迁移重建）。

```bash
cd deploy
psql -h <host> -p 5432 -U approval_owner -d approval_dev -f reset-demo-data.sql
sudo systemctl restart approval-server
```

要点：

- 脚本会 `drop schema public cascade`，**生产库禁止执行**；执行前先 `pg_dump` 备份。
- 只删数据不行：角色、权限、部门、节点库、内置流程都是 Flyway 种子，迁移只执行一次；必须连 `flyway_schema_history` 一起清掉，让 Flyway 从 V1 重跑。
- 重启后 Flyway 会执行到最新版本（当前 V23），脚本末尾附了逐项验证 SQL。
- 重建后系统只有 `admin` 一个账号；**提交审批前必须先在页面创建部门主管与 `FINANCE` 角色用户**，否则审批人解析会按 fail-fast 阻断。
- 管理员建完用户后，记得把部门的 `manager_id` 指向该部门主管，否则 `DEPT` 规则同样解析不到人。

