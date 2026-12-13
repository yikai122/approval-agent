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
cd spring && mvn test        # 全量用例，必须全绿
cd vue && pnpm build         # vue-tsc 类型检查 + 打包
cd agent && uv run pytest
```

没有跑通验证就不要声称完成。

## 数据流与边界

- **只有 spring 直连数据库**；spring 与 agent 通过 HTTP 交互，agent 不碰业务库。
- 前端只调 spring；不允许前端直连数据库或第三方服务代写业务数据。
- 认证与授权在 `spring/identity`；业务数据读写只在本模块 `service`，跨模块只依赖对方的 `contract` 包。
- 文档入口见 `docs/README.md`：接口契约以 `docs/api.md` 与代码为准，安全基线以 `docs/security.md` 为准，表结构规范以 `docs/db-design.md` 与已执行的 Flyway 迁移为准，范围见 `docs/scope/`。
- 大模型与 Agent 设计单独放在 `docs/ai/`；它是增强能力，**不得进入提交与审批主链路**，不可用时必须正常降级、不影响业务功能。
- 外部参考文档在 `docs/external/`，只作背景，不入库、不作验收。

## 硬约束

- 登录凭证用 `HttpOnly; Secure; SameSite=Lax` Cookie，**禁止**把 token 放进 `localStorage` / `sessionStorage`。
- CSRF 已关闭：依赖 `SameSite=Lax`，写请求只收 `application/json`；不提供 `/api/auth/csrf`。
- 接口统一返回 `{code, message, data}`，`code=0` 表示成功；`4002` 表示需要图形验证码。
- 密码 BCrypt strength 12，长度 8–128；失败 2 次要求验证码，失败 5 次锁定 15 分钟；不做密码历史、强制改密与周期过期。
- 会话：空闲 30 分钟、绝对 8 小时、并发最多 5 个；踢线后下一次请求必须 401。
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

<!-- dsh-openwolf:start -->
# Code Map
Generated 2026-12-13T07:26:43.438Z · 255 files · 28132 lines · 0.47s

## ./
- `ApprovalFlowTest.java` — 0 lines
- `README.md` — 93 lines · 企业审批审核 Agent。**三个独立项目**，各自有独立的构建、依赖和部署单元：

## agent
- `agent/pyproject.toml` — 32 lines · [build-system]
- `agent/uv.lock` — 0 lines · [file too large]

## agent/app
- `agent/app/__init__.py` — 1 lines · 审批审核 Agent 服务包。
- `agent/app/config.py` — 33 lines · Settings, get_settings · 运行时配置，全部来自环境变量，前缀统一为 AGENT_。
- `agent/app/main.py` — 34 lines · healthz, readyz · 存活探针，部署时由 systemd / Nginx 检查。

## agent/tests
- `agent/tests/test_health.py` — 22 lines · test_healthz, test_readyz_reports_degraded_when_java_unreachable · 2 functions

## deploy
- `deploy/README.md` — 244 lines · | 账号 | 用途 | 权限 | 使用位置 |
- `deploy/reset-demo-data.sql` — 60 lines · drop schema public cascade;

## deploy/frp
- `deploy/frp/frpc.toml` — 28 lines · serverAddr = "YOUR_PUBLIC_HOST"
- `deploy/frp/frps.toml` — 24 lines · bindAddr = "0.0.0.0"

## deploy/nginx
- `deploy/nginx/api.example.com.conf` — 55 lines · server {
- `deploy/nginx/app.example.com.conf` — 42 lines · server {
- `deploy/nginx/approval-limits.conf` — 7 lines · limit_req_zone $binary_remote_addr zone=approval_login:10m rate=10r/m;

## deploy/nginx/snippets
- `deploy/nginx/snippets/approval-proxy.conf` — 12 lines · proxy_http_version 1.1;
- `deploy/nginx/snippets/approval-tls.conf` — 15 lines · ssl_protocols TLSv1.2 TLSv1.3;

## deploy/systemd
- `deploy/systemd/approval-agent.service` — 34 lines · [Unit]
- `deploy/systemd/approval-server.service` — 38 lines · [Unit]
- `deploy/systemd/approval.env.example` — 21 lines · DB_URL=jdbc:postgresql://127.0.0.1:5432/approval

## docs
- `docs/api.md` — 378 lines · 统一响应：
- `docs/credential-policy.md` — 63 lines · | 项目 | 内容 |
- `docs/db-design.md` — 754 lines · | 项目 | 内容 |
- `docs/org-design.md` — 297 lines · | 项目 | 内容 |
- `docs/reference-implementations.md` — 156 lines · | 项目 | 内容 |
- `docs/security.md` — 400 lines · > 适用范围：本仓库（审批 Agent 新工程）从零搭建阶段的安全约束。
- `docs/workflow-config-design.md` — 242 lines · | 项目 | 内容 |
- `docs/workflow-schema-refactor.md` — 190 lines · | 项目 | 内容 |

## scripts
- `scripts/create-dev-db.sh` — 27 lines · set -euo pipefail
- `scripts/dev.ps1` — 32 lines · param(

## spring
- `spring/mvnw` — 295 lines · set -euf
- `spring/mvnw.cmd` — 189 lines · <# : batch portion
- `spring/pom.xml` — 121 lines · <?xml version="1.0" encoding="UTF-8"?>

## spring/src/main/java/com/approval
- `spring/src/main/java/com/approval/ApprovalApplication.java` — 14 lines · ApprovalApplication, main · @SpringBootApplication

## spring/src/main/java/com/approval/approval/controller
- `spring/src/main/java/com/approval/approval/controller/OrderApprovalController.java` — 187 lines · OrderApprovalController · @RestController

## spring/src/main/java/com/approval/approval/dto
- `spring/src/main/java/com/approval/approval/dto/OrderActionRequest.java` — 9 lines · public record OrderActionRequest(
- `spring/src/main/java/com/approval/approval/dto/OrderCreateRequest.java` — 94 lines · public record OrderCreateRequest(
- `spring/src/main/java/com/approval/approval/dto/OrderHeaderView.java` — 61 lines · public record OrderHeaderView(
- `spring/src/main/java/com/approval/approval/dto/OrderItemRequest.java` — 56 lines · public record OrderItemRequest(
- `spring/src/main/java/com/approval/approval/dto/OrderItemView.java` — 27 lines · public record OrderItemView(
- `spring/src/main/java/com/approval/approval/dto/OrderTaskView.java` — 14 lines · public record OrderTaskView(

## spring/src/main/java/com/approval/approval/entity
- `spring/src/main/java/com/approval/approval/entity/OrderHeader.java` — 33 lines · OrderHeader · @Data
- `spring/src/main/java/com/approval/approval/entity/OrderHeaderChange.java` — 67 lines · OrderHeaderChange · @Data
- `spring/src/main/java/com/approval/approval/entity/OrderItem.java` — 50 lines · OrderItem · @Data
- `spring/src/main/java/com/approval/approval/entity/WorkEffort.java` — 43 lines · WorkEffort · @Data
- `spring/src/main/java/com/approval/approval/entity/WorkEffortNode.java` — 38 lines · WorkEffortNode · @Data
- `spring/src/main/java/com/approval/approval/entity/WorkEffortPartyAssignment.java` — 40 lines · WorkEffortPartyAssignment · @Data
- `spring/src/main/java/com/approval/approval/entity/WorkEffortStatus.java` — 31 lines · WorkEffortStatus · @Data

## spring/src/main/java/com/approval/approval/mapper
- `spring/src/main/java/com/approval/approval/mapper/OrderHeaderChangeMapper.java` — 20 lines · OrderHeaderChangeMapper, findLatest · @Mapper
- `spring/src/main/java/com/approval/approval/mapper/OrderHeaderMapper.java` — 9 lines · OrderHeaderMapper · @Mapper
- `spring/src/main/java/com/approval/approval/mapper/OrderItemMapper.java` — 28 lines · OrderItemMapper, findByChange, deleteByChangeId · @Mapper
- `spring/src/main/java/com/approval/approval/mapper/WorkEffortMapper.java` — 18 lines · WorkEffortMapper, findByOrderId · @Mapper
- `spring/src/main/java/com/approval/approval/mapper/WorkEffortNodeMapper.java` — 21 lines · WorkEffortNodeMapper, findByInstance · @Mapper
- `spring/src/main/java/com/approval/approval/mapper/WorkEffortPartyAssignmentMapper.java` — 47 lines · WorkEffortPartyAssignmentMapper, findByNode, in, findByAssigneeDone, findByInstance, findPending · @Mapper
- `spring/src/main/java/com/approval/approval/mapper/WorkEffortStatusMapper.java` — 21 lines · WorkEffortStatusMapper, findByInstance · @Mapper

## spring/src/main/java/com/approval/approval/service
- `spring/src/main/java/com/approval/approval/service/OrderApprovalService.java` — 448 lines · OrderApprovalService · @Service
- `spring/src/main/java/com/approval/approval/service/OrderDocumentService.java` — 492 lines · OrderDocumentService · @Service

## spring/src/main/java/com/approval/audit
- `spring/src/main/java/com/approval/audit/AuditService.java` — 53 lines · AuditService, record, truncate · @Slf4j
- `spring/src/main/java/com/approval/audit/SysAuditLog.java` — 26 lines · SysAuditLog · @Data
- `spring/src/main/java/com/approval/audit/SysAuditLogMapper.java` — 8 lines · SysAuditLogMapper · @Mapper

## spring/src/main/java/com/approval/auth
- `spring/src/main/java/com/approval/auth/AuthController.java` — 294 lines · AuthController · @RestController
- `spring/src/main/java/com/approval/auth/CaptchaService.java` — 125 lines · CaptchaService · @Service
- `spring/src/main/java/com/approval/auth/LoginAttemptService.java` — 70 lines · LoginAttemptService · @Slf4j
- `spring/src/main/java/com/approval/auth/SecretCipher.java` — 89 lines · SecretCipher · @Slf4j
- `spring/src/main/java/com/approval/auth/SessionController.java` — 65 lines · SessionController · @RestController
- `spring/src/main/java/com/approval/auth/SessionMeta.java` — 15 lines · public record SessionMeta(
- `spring/src/main/java/com/approval/auth/SessionMetaRegistry.java` — 76 lines · SessionMetaRegistry · @Component
- `spring/src/main/java/com/approval/auth/TotpService.java` — 132 lines · TotpService · @Service

## spring/src/main/java/com/approval/auth/dto
- `spring/src/main/java/com/approval/auth/dto/CaptchaView.java` — 8 lines · public record CaptchaView(String image, int expiresIn) {
- `spring/src/main/java/com/approval/auth/dto/CsrfView.java` — 4 lines · public record CsrfView(String headerName, String token) {
- `spring/src/main/java/com/approval/auth/dto/CurrentUserView.java` — 13 lines · public record CurrentUserView(
- `spring/src/main/java/com/approval/auth/dto/LoginRequest.java` — 18 lines · public record LoginRequest(
- `spring/src/main/java/com/approval/auth/dto/LoginResponse.java` — 12 lines · requireMfa, authenticated · public record LoginResponse(boolean mfaRequired, CurrentUserView user) {
- `spring/src/main/java/com/approval/auth/dto/MfaCodeRequest.java` — 11 lines · public record MfaCodeRequest(
- `spring/src/main/java/com/approval/auth/dto/MfaDisableRequest.java` — 9 lines · public record MfaDisableRequest(
- `spring/src/main/java/com/approval/auth/dto/MfaSetupView.java` — 4 lines · public record MfaSetupView(String secret, String otpauthUri) {
- `spring/src/main/java/com/approval/auth/dto/SessionView.java` — 19 lines · public record SessionView(

## spring/src/main/java/com/approval/bootstrap
- `spring/src/main/java/com/approval/bootstrap/AdminInitializer.java` — 88 lines · AdminInitializer · @Slf4j

## spring/src/main/java/com/approval/common
- `spring/src/main/java/com/approval/common/ApiResponse.java` — 16 lines · ok, error · public record ApiResponse<T>(int code, String message, T data) {
- `spring/src/main/java/com/approval/common/BaseEntity.java` — 22 lines · BaseEntity · @Data
- `spring/src/main/java/com/approval/common/BusinessException.java` — 33 lines · BusinessException, this, super, notFound, conflict · @Getter
- `spring/src/main/java/com/approval/common/GlobalExceptionHandler.java` — 54 lines · GlobalExceptionHandler · @Slf4j
- `spring/src/main/java/com/approval/common/JsonbStringTypeHandler.java` — 42 lines · JsonbStringTypeHandler, setNonNullParameter, getNullableResult · @MappedTypes(String.class)
- `spring/src/main/java/com/approval/common/PageResult.java` — 18 lines · of · public record PageResult<T>(List<T> records, long total, long page, long size) {

## spring/src/main/java/com/approval/config
- `spring/src/main/java/com/approval/config/AuditFieldHandler.java` — 52 lines · AuditFieldHandler, insertFill, strictInsertFill, updateFill, strictUpdateFill, currentUserId · @Component
- `spring/src/main/java/com/approval/config/MybatisPlusConfig.java` — 20 lines · MybatisPlusConfig, mybatisPlusInterceptor · @Configuration
- `spring/src/main/java/com/approval/config/SecurityConfig.java` — 132 lines · SecurityConfig · @Configuration
- `spring/src/main/java/com/approval/config/SecurityProperties.java` — 19 lines · @ConfigurationProperties(prefix = "app.security")

## spring/src/main/java/com/approval/reference/controller
- `spring/src/main/java/com/approval/reference/controller/ReferenceController.java` — 63 lines · ReferenceController · @RestController

## spring/src/main/java/com/approval/reference/dto
- `spring/src/main/java/com/approval/reference/dto/ReferenceViews.java` — 30 lines · ReferenceViews · public final class ReferenceViews {

## spring/src/main/java/com/approval/reference/entity
- `spring/src/main/java/com/approval/reference/entity/RefBudget.java` — 29 lines · RefBudget · @Data
- `spring/src/main/java/com/approval/reference/entity/RefInvoice.java` — 34 lines · RefInvoice · @Data
- `spring/src/main/java/com/approval/reference/entity/RefPolicy.java` — 32 lines · RefPolicy · @Data
- `spring/src/main/java/com/approval/reference/entity/RefVendor.java` — 29 lines · RefVendor · @Data

## spring/src/main/java/com/approval/reference/mapper
- `spring/src/main/java/com/approval/reference/mapper/RefBudgetMapper.java` — 41 lines · RefBudgetMapper, findActive, and, listActive · @Mapper
- `spring/src/main/java/com/approval/reference/mapper/RefInvoiceMapper.java` — 31 lines · RefInvoiceMapper, findByVendorAndNo, listByVendor · @Mapper
- `spring/src/main/java/com/approval/reference/mapper/RefPolicyMapper.java` — 39 lines · RefPolicyMapper, and, findEffective, listByCode · @Mapper
- `spring/src/main/java/com/approval/reference/mapper/RefVendorMapper.java` — 30 lines · RefVendorMapper, findActiveByNormalizedName, and, listByKeyword · @Mapper

## spring/src/main/java/com/approval/reference/service
- `spring/src/main/java/com/approval/reference/service/ReferenceQueryService.java` — 88 lines · ReferenceQueryService · @Service

## spring/src/main/java/com/approval/security
- `spring/src/main/java/com/approval/security/DbUserDetailsService.java` — 42 lines · DbUserDetailsService, loadUserByUsername · @Service
- `spring/src/main/java/com/approval/security/LoginUser.java` — 78 lines · LoginUser · @Getter
- `spring/src/main/java/com/approval/security/RestAccessDeniedHandler.java` — 31 lines · RestAccessDeniedHandler, handle · @Component
- `spring/src/main/java/com/approval/security/RestAuthenticationEntryPoint.java` — 31 lines · RestAuthenticationEntryPoint, commence · @Component
- `spring/src/main/java/com/approval/security/SessionAbsoluteTimeoutFilter.java` — 43 lines · SessionAbsoluteTimeoutFilter · public class SessionAbsoluteTimeoutFilter extends OncePerRequestFilter {
- `spring/src/main/java/com/approval/security/SessionKeys.java` — 28 lines · SessionKeys · public final class SessionKeys {
- `spring/src/main/java/com/approval/security/SessionRevocationFilter.java` — 54 lines · SessionRevocationFilter · public class SessionRevocationFilter extends OncePerRequestFilter {
- `spring/src/main/java/com/approval/security/SpaCsrfTokenRequestHandler.java` — 34 lines · SpaCsrfTokenRequestHandler, handle, resolveCsrfTokenValue · public final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

## spring/src/main/java/com/approval/system/controller
- `spring/src/main/java/com/approval/system/controller/DepartmentController.java` — 83 lines · DepartmentController · @RestController
- `spring/src/main/java/com/approval/system/controller/RoleController.java` — 103 lines · RoleController · @RestController
- `spring/src/main/java/com/approval/system/controller/UserController.java` — 108 lines · UserController · @RestController

## spring/src/main/java/com/approval/system/dto
- `spring/src/main/java/com/approval/system/dto/DepartmentRequest.java` — 24 lines · public record DepartmentRequest(
- `spring/src/main/java/com/approval/system/dto/DepartmentView.java` — 16 lines · public record DepartmentView(
- `spring/src/main/java/com/approval/system/dto/PasswordResetRequest.java` — 11 lines · public record PasswordResetRequest(
- `spring/src/main/java/com/approval/system/dto/RoleBrief.java` — 4 lines · public record RoleBrief(Long id, String code, String name) {
- `spring/src/main/java/com/approval/system/dto/RoleRequest.java` — 23 lines · public record RoleRequest(
- `spring/src/main/java/com/approval/system/dto/RoleView.java` — 15 lines · public record RoleView(
- `spring/src/main/java/com/approval/system/dto/UserCreateRequest.java` — 36 lines · public record UserCreateRequest(
- `spring/src/main/java/com/approval/system/dto/UserUpdateRequest.java` — 26 lines · public record UserUpdateRequest(
- `spring/src/main/java/com/approval/system/dto/UserView.java` — 20 lines · public record UserView(

## spring/src/main/java/com/approval/system/entity
- `spring/src/main/java/com/approval/system/entity/SysDepartment.java` — 26 lines · SysDepartment · @Data
- `spring/src/main/java/com/approval/system/entity/SysPermission.java` — 20 lines · SysPermission · @Data
- `spring/src/main/java/com/approval/system/entity/SysRole.java` — 20 lines · SysRole · @Data
- `spring/src/main/java/com/approval/system/entity/SysUser.java` — 32 lines · SysUser · @Data

## spring/src/main/java/com/approval/system/mapper
- `spring/src/main/java/com/approval/system/mapper/RolePermissionRow.java` — 9 lines · RolePermissionRow · @Data
- `spring/src/main/java/com/approval/system/mapper/SysDepartmentMapper.java` — 22 lines · SysDepartmentMapper, findByCode, count, countUsers · @Mapper
- `spring/src/main/java/com/approval/system/mapper/SysPermissionMapper.java` — 9 lines · SysPermissionMapper · @Mapper
- `spring/src/main/java/com/approval/system/mapper/SysRoleMapper.java` — 40 lines · SysRoleMapper, findRoleCodesByUserId, findRolesByUserId, findPermissionCodesByUserId · @Mapper
- `spring/src/main/java/com/approval/system/mapper/SysRolePermissionMapper.java` — 25 lines · SysRolePermissionMapper, insert, deleteByRoleId, findPermissionIdsByRoleId, findAllRows · @Mapper
- `spring/src/main/java/com/approval/system/mapper/SysUserMapper.java` — 98 lines · SysUserMapper · @Mapper
- `spring/src/main/java/com/approval/system/mapper/SysUserRoleMapper.java` — 37 lines · SysUserRoleMapper, insert, deleteByUserId, findRoleIdsByUserId, countByRoleId · @Mapper
- `spring/src/main/java/com/approval/system/mapper/UserRoleRow.java` — 11 lines · UserRoleRow · @Data

## spring/src/main/java/com/approval/system/service
- `spring/src/main/java/com/approval/system/service/DepartmentService.java` — 120 lines · DepartmentService · @Service
- `spring/src/main/java/com/approval/system/service/RoleService.java` — 150 lines · RoleService · @Service
- `spring/src/main/java/com/approval/system/service/UserService.java` — 220 lines · UserService · @Service

##…
(rendered map truncated at 16384 bytes)
<!-- dsh-openwolf:end -->
