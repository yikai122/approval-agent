# 接口清单（v0.1）

统一响应：

```json
{ "code": 0, "message": "ok", "data": {} }
```

- `code = 0` 表示成功，其余为错误码（400/401/403/404/409/500）。
- 未登录返回 `401`；无权限返回 `403`；参数错误返回 `400`。
- 所有写请求（POST/PUT/PATCH/DELETE）必须带 CSRF 头。
- 标注「（规划）」的接口属于企业权限基线 V25+，当前代码尚未实现；契约以 [permission.md](./design/permission.md) 第 8 节为准。
- 下方接口表中的 `order:*` 是当前实现；V29 后统一为 `approval:order:*`，`system:audit:list` 改为 `system:auditlog:list`，见文末规划节。

## 认证

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/api/auth/csrf` | 公开 | 获取 CSRF token，同时建立匿名会话 |
| GET | `/api/auth/captcha` | 公开 | 获取图形验证码（PNG Base64，2 分钟有效，一次性） |
| POST | `/api/auth/login` | 公开 | 用户名密码登录 |
| GET | `/api/auth/me` | 登录 | 当前用户、角色、权限 |
| GET | `/api/auth/menus` | 登录 | 当前用户菜单树（`DIR` / `MENU`） |
| POST | `/api/auth/logout` | 登录 | 销毁会话 |
| PUT | `/api/auth/password` | 登录 | 自助改密：当前密码 + 新密码；成功后其它会话失效 |
| GET | `/api/auth/sessions` | 登录 | 本人在线会话列表 |
| DELETE | `/api/auth/sessions/{id}` | 登录 | 把指定会话踢下线 |

### GET /api/auth/captcha

```json
{ "code": 0, "message": "ok", "data": { "image": "data:image/png;base64,...", "expiresIn": 120 } }
```

连续失败 2 次后（同一会话或该账号累计），登录必须携带验证码。验证码一次性，校验失败也会作废。

### GET /api/auth/sessions

```json
{
  "code": 0,
  "data": [
    { "id": "3f2b...", "ip": "10.0.0.8", "userAgent": "Mozilla/5.0 ...", "loginAt": 1765540000000, "lastSeenAt": 1765541800000, "current": true }
  ]
}
```

`id` 是随机串，与会话 Cookie 的值无关，仅用于踢线接口。

### DELETE /api/auth/sessions/{id}

成功返回 `{ "code": 0 }`。目标会话的下一次请求返回 `401 会话已失效，请重新登录`。

### GET /api/auth/csrf

```json
{ "code": 0, "message": "ok", "data": { "headerName": "X-XSRF-TOKEN", "token": "..." } }
```

### POST /api/auth/login

```json
{ "username": "admin", "password": "********", "captchaCode": "A3KD" }
```

`captchaCode` 在未触发验证码时可省略；服务端要求验证码时缺失会返回 `code=4002`。

登录成功：

```json
{ "code": 0, "message": "ok", "data": { "passwordChangeRequired": false, "user": { "id": 1, "username": "admin", "roles": ["ADMIN"], "permissions": ["system:user:list"] } } }
```

`passwordChangeRequired = true` 表示管理员刚重置密码：除改密、登出、`/api/auth/me` 外，其它接口返回 `403 请先修改密码`。

失败统一返回：

```json
{ "code": 401, "message": "用户名或密码错误" }
```

## 用户

| 方法 | 路径 | 权限 |
|---|---|---|
| GET | `/api/system/users?page=1&size=10&keyword=` | `system:user:list` |
| GET | `/api/system/users/{id}` | `system:user:list` |
| POST | `/api/system/users` | `system:user:create` |
| PUT | `/api/system/users/{id}` | `system:user:update` |
| PUT | `/api/system/users/{id}/password` | `system:user:reset-password` |
| PUT | `/api/system/users/{id}/unlock` | `system:user:unlock` |
| DELETE | `/api/system/users/{id}` | `system:user:delete` |

创建：

```json
{
  "username": "zhangsan",
  "password": "至少12位密码",
  "nickname": "张三",
  "email": "zhangsan@example.com",
  "phone": "13800000000",
  "status": 0,
  "roleIds": [2]
}
```

更新（不传 `null` 表示清空非必填字段）：

```json
{
  "nickname": "张三",
  "email": "zhangsan@example.com",
  "phone": "13800000000",
  "status": 0,
  "roleIds": [2, 3]
}
```

重置密码：

```json
{ "password": "至少12位新密码" }
```

分页响应：

```json
{
  "code": 0,
  "data": {
    "records": [
      {
        "id": 1,
        "username": "admin",
        "nickname": "系统管理员",
        "status": 0,
        "roles": [{ "id": 1, "code": "ADMIN", "name": "系统管理员" }],
        "lastLoginAt": "2026-12-12T10:00:00+08:00",
        "createdAt": "2026-12-12T09:00:00+08:00"
      }
    ],
    "total": 1,
    "page": 1,
    "size": 10
  }
}
```

## 角色与权限

| 方法 | 路径 | 权限 |
|---|---|---|
| GET | `/api/system/roles?page=1&size=10&keyword=` | `system:role:list` |
| GET | `/api/system/roles/options` | `system:role:list` 或 `system:user:list` |
| GET | `/api/system/permissions` | `system:role:list` 或 `system:user:list` |
| POST | `/api/system/roles` | `system:role:create` |
| PUT | `/api/system/roles/{id}` | `system:role:update` |
| DELETE | `/api/system/roles/{id}` | `system:role:delete` |

创建/更新：

```json
{
  "code": "APPROVER",
  "name": "审批人",
  "description": "部门审批",
  "permissionIds": [1, 2, 5]
}
```

约束：

- `code` 大写字母开头，仅字母、数字、下划线。
- 内置 `ADMIN` 角色不可改标识、不可删除。
- 角色下仍有用户时不可删除。

## 部门

| 方法 | 路径 | 权限 |
|---|---|---|
| GET | `/api/system/departments` | `system:dept:list` 或 `system:user:list` |
| POST | `/api/system/departments` | `system:dept:create` |
| PUT | `/api/system/departments/{id}` | `system:dept:update` |
| DELETE | `/api/system/departments/{id}` | `system:dept:delete` |

```json
{ "code": "TECH", "name": "技术部", "managerId": 3, "description": "研发", "order": 1 }
```

约束：编码大写字母开头；部门下仍有用户时不可删除。

## 单据与审批

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| POST | `/api/orders/draft` | `approval:order:create` | 新建暂存单据，返回 `id` |
| PUT | `/api/orders/{id}/draft` | `approval:order:create` | 更新暂存单据（仅申请人、仅 DRAFT） |
| POST | `/api/orders/{id}/submit` | `approval:order:create` | 提交暂存单据，进入审批流程 |
| DELETE | `/api/orders/{id}` | `approval:order:create` | 删除暂存或已撤回单据 |
| POST | `/api/orders` | `approval:order:create` | 直接创建并提交单据（兼容旧调用） |
| GET | `/api/orders?page=&size=&status=&orderType=` | `approval:order:view` | 我的单据（含暂存），可按类型/状态过滤 |
| GET | `/api/orders/initiated?page=&size=&status=&orderType=` | `approval:order:view` | 已发起（与“我的单据”同一数据集） |
| GET | `/api/orders/todo?page=&size=` | `approval:order:view` | 待办：当前轮到我审批 |
| GET | `/api/orders/done?page=&size=` | `approval:order:view` | 已办：我已处理过的单据 |
| GET | `/api/orders/all?page=&size=&status=&orderType=` | `approval:order:view` | 全部单据：按当前用户数据范围过滤 |
| GET | `/api/orders/{id}` | `approval:order:view` | 详情（申请人/审批人/管理员/数据范围内可见） |
| POST | `/api/orders/{id}/approve` | `approval:order:approve` | 通过 |
| POST | `/api/orders/{id}/reject` | `approval:order:approve` | 驳回，意见必填 |
| POST | `/api/orders/{id}/withdraw` | `approval:order:view` | 撤回，仅申请人 |

创建与暂存共用同一份请求体：

```json
{
  "title": "采购服务器与交换机",
  "orderType": "PURCHASE",
  "reason": "机房扩容",
  "invoiceNo": "FP20261213001",
  "invoiceDate": "2026-12-12",
  "paymentMethod": "TRANSFER",
  "urgency": "HIGH",
  "budgetId": 1,
  "costCenter": "CC-1001",
  "projectCode": "PRJ-9",
  "relatedOrderNo": "HT-2026-001",
  "attachmentCount": 2,
  "vendorId": 1,
  "purchaseMode": "INQUIRY",
  "expectArrivalDate": "2026-12-20",
  "contractNo": "HT-2026-001",
  "paymentTerms": "月结30天",
  "items": [
    {
      "itemName": "服务器",
      "quantity": 2,
      "unitPrice": 4300,
      "unit": "台",
      "spec": "2U 双路",
      "categoryCode": "IT-HW",
      "materialCode": "M-001",
      "taxRate": 0.13,
      "discountAmount": 0
    }
  ]
}
```

- `orderType` 取值 `PURCHASE`（采购）或 `EXPENSE_REIMBURSEMENT`（费用报销）。
- 金额口径按 ERP 惯例：`unitPrice` 为**不含税单价**，行不含税金额 = `quantity × unitPrice - discountAmount`，
  行税额 = 不含税金额 × `taxRate`，行价税合计 = 不含税 + 税额；单据头 `amountExTax` / `taxAmount` / `totalAmount`
  由明细汇总，服务端不信任前端传入的金额。
- `items` 至少一条。`taxRate` 取值 `[0, 1)`（0.13 表示 13%），折扣不能大于行金额。
- 字段分三类，命名见 [db-design.md](./db-design.md) 3.2：
  - 通用：`invoiceNo` `invoiceDate` `paymentMethod` `urgency` `budgetId` `costCenter` `projectCode` `relatedOrderNo` `attachmentCount`；
  - 采购专属：`vendorId` `purchaseMode` `expectArrivalDate` `contractNo` `paymentTerms`；
  - 报销专属：`expenseCategory` `expenseDate` `payeeName` `payeeAccount` `reimbursementType` `loanOffsetAmount`。
- 枚举取值：`paymentMethod` ∈ `TRANSFER/MONTHLY/PREPAY/CHECK/CASH/OTHER`；`urgency` ∈ `LOW/NORMAL/HIGH/URGENT`；
  `purchaseMode` ∈ `DIRECT/INQUIRY/TENDER/FRAMEWORK`；`expenseCategory` ∈ `TRAVEL/OFFICE/ENTERTAIN/TRANSPORT/OTHER`；
  `reimbursementType` ∈ `PUBLIC/PRIVATE`。
- **暂存宽松、提交严格**：类型专属字段在暂存/保存时可为空，提交时校验最小必填集合——
  采购 = `expectArrivalDate` + 每行 `unit`；报销 = `expenseCategory` + `expenseDate` + `payeeName`。
- `vendorId` / `budgetId` 必须是存在且启用的参考数据；`vendorName` 等快照由服务端按 id 解析，**不接受客户端传入**。
- `payeeAccount` 库内保存完整值，接口一律只返回 `****` + 后 4 位，日志不记录；
  编辑暂存单时**未传该字段（或回传的是脱敏串）表示保持原值**，不会清空或写入脱敏串。
- 单据号 `orderNo` 由服务端生成，形如 `SO202612130012144D72`。
- 暂存可重复保存；提交后内容锁定，不再允许修改。

状态机：

```text
DRAFT → PENDING → APPROVED / REJECTED / WITHDRAWN
DRAFT / WITHDRAWN → 已删除
```

审批链路：部门主管 → 系统管理员。申请人本人是某一级审批人时，该级按规则跳过；
链路在提交时固化到 `work_effort_node` 与 `work_effort_party_assignment`，审批过程中主管变更不影响已有单据。

详情响应包含 `orderNo`、`amountExTax` / `taxAmount` / `totalAmount`、新单据业务字段（发票、付款方式、
紧急程度、预算、成本中心、项目号、供应商、采购方式、期望到货日、费用类别、费用日期、收款人、
脱敏后的收款账号、借款冲销等）以及
`items`（明细：`seqNo/itemName/description/quantity/unitPrice/unit/spec/categoryCode/materialCode/
taxRate/amountExTax/taxAmount/discountAmount/amount`）、
`tasks`（每步：`stepNo/nodeName/assigneeName/status/comment/decidedAt`）与 `canApprove` / `canWithdraw`。

单据结构（表名复用 OFBiz 实体名）：
`order_header` 存身份与状态，内容在 `order_header_change`，行项目在 `order_item`；
流程运行在 `work_effort` / `work_effort_node`，人工待办在 `work_effort_party_assignment`，
操作流水追加到 `work_effort_status`。已提交单据不覆盖修改。

## 参考数据

只读接口，服务于单据查看与审批判断；参考层只由导入脚本写入，不提供写接口。
权限复用 `approval:order:view`（参考数据不单独设权限码）。

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/api/reference/vendors?keyword=` | `approval:order:view` | 供应商列表，按名称模糊搜索，最多 50 条 |
| GET | `/api/reference/invoices?vendorId=` | `approval:order:view` | 该供应商的历史发票，按开票日期倒序，最多 50 条 |
| GET | `/api/reference/budgets?deptId=&periodCode=` | `approval:order:view` | 部门某期间的生效预算；无记录时 `data=null` |
| GET | `/api/reference/budget-list?deptId=&periodCode=` | `approval:order:view` | 预算下拉列表，两个过滤条件都可空，最多 50 条 |
| GET | `/api/reference/policies?policyCode=` | `approval:order:view` | 当前生效的制度版本；`policyCode` 为空时返回全部，最多 50 条 |

响应字段：

- 供应商：`id`、`vendorCode`、`name`、`normalizedName`、`status`、`isSynthetic`
- 发票：`id`、`invoiceNo`、`vendorId`、`amount`、`currency`、`invoiceDate`、`status`
- 预算：`id`、`deptId`、`periodCode`、`totalAmount`、`usedAmount`、`versionNo`、`status`
- 制度：`id`、`policyCode`、`title`、`versionNo`、`effectiveFrom`、`effectiveTo`、`status`、`sourceName`

## 流程管理

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/api/workflows` | `workflow:list` | 流程模板列表（含当前发布版本与节点数） |
| GET | `/api/workflows/{id}` | `workflow:list` | 流程模板详情：节点、审批人规则、流转 |
| POST | `/api/workflows` | `workflow:update` | 新建流程模板 |
| POST | `/api/workflows/{id}/versions` | `workflow:update` | 新建草稿版本 |
| GET | `/api/workflows/versions/{versionId}` | `workflow:list` | 按版本读取草稿：节点与流转 |
| PUT | `/api/workflows/versions/{versionId}` | `workflow:update` | 保存草稿：整版覆盖节点与流转 |
| POST | `/api/workflows/versions/{versionId}/publish` | `workflow:update` | 发布版本；同模板旧版本自动停用 |
| POST | `/api/workflows/{id}/disable` | `workflow:update` | 停用流程模板 |

内置两份模板：`PURCHASE_DEFAULT`（采购申请）、`EXPENSE_DEFAULT`（费用报销），
节点为 `SUBMIT → DEPT_MANAGER → ADMIN → END`，审批人规则分别是“部门负责人”和“角色 ADMIN”。

单据提交时会锁定流程版本（`work_effort.flow_version_id`）并保存定义快照；
后续模板变更不影响已发起的单据。

## 节点管理

节点库是跨流程复用的节点定义；流程模板引用节点，发布时把节点配置快照进活动。

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/api/workflow-nodes` | `workflow:node:list` | 节点库列表（含办理人配置） |
| GET | `/api/workflow-nodes/{id}` | `workflow:node:list` | 节点详情 |
| POST | `/api/workflow-nodes` | `workflow:node:create` | 新增节点 |
| PUT | `/api/workflow-nodes/{id}` | `workflow:node:update` | 修改节点与办理人 |
| DELETE | `/api/workflow-nodes/{id}` | `workflow:node:delete` | 删除节点；被流程引用时拒绝 |

节点字段：

- `code`：大写字母、数字、下划线，以字母开头，全局唯一
- `name`：节点名称
- `executorType`：`MANUAL`（人工）或 `AGENT`（Agent 执行）
- `config`：JSON 字符串；Agent 节点在 `config.agent` 内存 profile、模型、Prompt 版本、工具白名单、预算与 `canApprove`
- `status`：0 启用 / 1 停用
- `participants`：人工节点的办理人规则数组；`ruleType = USER` 需 `sourceId` 为用户 ID；`ruleType = DEPT` 的 `sourceId` 为空表示申请人所在部门，`deptScope` 为 `MANAGER` 或 `ALL`；`ruleType = ROLE` 需 `sourceId` 为角色 ID，展开为该角色下全部在职用户

约束：

- 人工节点至少一条办理人规则；Agent 节点不能配置办理人规则。
- 用户账号由系统随机生成，节点办理人只按 `sys_user.id` 引用；部门按 `sys_dept.id` 引用。
- 删除被流程引用的节点会被拒绝。

## 审计

| 方法 | 路径 | 权限 |
|---|---|---|
| GET | `/api/audit/logs` | `system:auditlog:list` |
| GET | `/api/audit/logs/export` | `system:auditlog:export` |
| GET | `/api/system/login-logs` | `system:loginlog:list` 或 `system:auditlog:list` |
| GET | `/api/system/login-logs/export` | `system:loginlog:export` |

查询参数：`page`、`size`、`category`（`AUTH` / `OPER`）、`eventType`、`module`、`action`、`actorName`、`targetType`、`targetId`、`result`（`SUCCESS` / `FAILED` / `SKIPPED`）、`traceId`、`startTime`、`endTime`（ISO-8601）。

导出：`GET` 两个 `export` 路径返回 `text/csv;charset=UTF-8`（带 BOM），沿用同一组筛选参数（不含分页），每次导出写一条 `AUDIT_EXPORTED` / `EXPORT_LOGIN_LOG` 审计；CSV 对 `= + - @` 等公式前缀做转义。

- 审计表只追加：`approval_app` 已撤销 `UPDATE/DELETE`，接口不提供修改或删除。
- 认证事件（`category=AUTH`）与业务操作（`category=OPER`）同表，按类别过滤。
- 业务操作的 `extra` 存放 `{"before":{...},"after":{...}}`，`trace_id` 与响应头 `X-Request-Id` 一致。

## 系统基础（V26 已实现）

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/api/system/permissions/tree` | `system:permission:list` | 资源树（DIR/MENU/BUTTON/API） |
| POST | `/api/system/permissions` | `system:permission:create` | 新增资源 |
| PUT | `/api/system/permissions/{id}` | `system:permission:update` | 修改资源 |
| DELETE | `/api/system/permissions/{id}` | `system:permission:delete` | 删除资源（有子资源或角色绑定时拒绝） |
| GET | `/api/system/sessions` | `system:session:list` | 全员在线会话（来自 sys_user_session） |
| DELETE | `/api/system/sessions/{id}` | `system:session:kick` | 管理员踢线并吊销库内记录 |
| GET | `/api/system/dicts/types` | `system:dict:list` | 字典类型分页 |
| GET | `/api/system/dicts/types/options` | `system:dict:list` 或 `system:role:list` | 字典类型下拉 |
| GET | `/api/system/dicts/types/{id}/data` | `system:dict:list` | 某类型的字典数据 |
| POST | `/api/system/dicts/types` | `system:dict:create` | 新增字典类型 |
| PUT | `/api/system/dicts/types/{id}` | `system:dict:update` | 修改字典类型 |
| DELETE | `/api/system/dicts/types/{id}` | `system:dict:delete` | 删除字典类型（连带软删字典数据） |
| POST | `/api/system/dicts/data` | `system:dict:create` | 新增字典数据 |
| PUT | `/api/system/dicts/data/{id}` | `system:dict:update` | 修改字典数据 |
| DELETE | `/api/system/dicts/data/{id}` | `system:dict:delete` | 删除字典数据 |
| GET | `/api/system/dicts/data/by-type/{dictType}` | 登录 | 按类型取启用字典项 |
| GET | `/api/system/configs` | `system:config:list` | 参数分页 |
| GET | `/api/system/configs/by-key/{configKey}` | `system:config:list` | 按 key 取参数 |
| POST | `/api/system/configs` | `system:config:create` | 新增参数 |
| PUT | `/api/system/configs/{id}` | `system:config:update` | 修改参数 |
| DELETE | `/api/system/configs/{id}` | `system:config:delete` | 删除参数 |
| GET | `/api/system/posts` | `system:post:list` | 岗位分页 |
| GET | `/api/system/posts/options` | `system:post:list` 或 `system:user:list` | 岗位下拉 |
| POST | `/api/system/posts` | `system:post:create` | 新增岗位 |
| PUT | `/api/system/posts/{id}` | `system:post:update` | 修改岗位 |
| DELETE | `/api/system/posts/{id}` | `system:post:delete` | 删除岗位；有用户关联时拒绝 |

## 企业权限基线接口（规划）

> 以下接口尚未实现，落地时按此契约补代码与测试。

### 认证增量

`POST /api/auth/login` 的成功响应：

```json
{ "passwordChangeRequired": false }
```

- `passwordChangeRequired = true`：管理员刚重置密码，只能访问改密与登出接口。

### 系统管理增量

- `GET /api/system/depts/tree`：部门树（`system:dept:list`，含 `ancestors` / `level` / `status`）
- `GET /api/system/login-logs`：登录日志分页（`system:loginlog:list`）
- `GET /api/system/sessions`：全员在线会话（`system:session:list`）
- `DELETE /api/system/sessions/{id}`：管理员踢线（`system:session:kick`）

### 权限码变更

- 原 `order:create` / `order:view` / `order:approve` 已改名为 `approval:order:*`。
- 原 `system:audit:list` 已改名为 `system:auditlog:list`。
- 新增 9 个管理码（权限资源、登录日志、在线会话、解锁/重置密码）；V26 已有字典/参数/岗位 12 个；V31 新增审计/登录日志导出 2 个；合计 45 个。完整清单见 [permission.md](./design/permission.md) 4.2，前端按钮常量与后端 `@PreAuthorize` 必须同步。

## Agent 集成（规划）

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/agent/v1/reviews` | 服务间签名 | agent 侧接口，spring 调用，异步受理预审 |
| POST | `/api/integrations/agent/callback` | 签名 + 时间戳 | agent 回调写回建议与证据 |

- 两条接口均为**规划中，尚未实现**；请求与回调字段见 [ai/integration.md](./ai/integration.md)。
- Agent 只写“建议”，不改变单据与流程状态；不可用时按无建议降级。

## 错误码

| HTTP | code | 场景 |
|---|---|---|
| 400 | 400 | 参数校验失败、业务规则不满足 |
| 400 | 4002 | 需要图形验证码，或其校验失败 |
| 401 | 401 | 未登录、会话过期或已被踢下线、密码错误 |
| 403 | 403 | 权限不足或 CSRF 校验失败 |
| 404 | 404 | 资源不存在 |
| 409 | 409 | 唯一约束冲突、存在关联引用 |
| 500 | 500 | 未预期异常（不返回堆栈） |
