# 接口清单（v0.1）

统一响应：

```json
{ "code": 0, "message": "ok", "data": {} }
```

- `code = 0` 表示成功，其余为错误码（400/401/403/404/409/500）。
- 未登录返回 `401`；无权限返回 `403`；参数错误返回 `400`。
- 所有写请求（POST/PUT/PATCH/DELETE）必须带 CSRF 头。

## 认证

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/api/auth/csrf` | 公开 | 获取 CSRF token，同时建立匿名会话 |
| GET | `/api/auth/captcha` | 公开 | 获取图形验证码（PNG Base64，2 分钟有效，一次性） |
| POST | `/api/auth/login` | 公开 | 用户名密码登录；若开启 MFA 返回 `mfaRequired=true` |
| POST | `/api/auth/login/mfa` | 公开 | 提交 6 位动态码，完成登录 |
| GET | `/api/auth/me` | 登录 | 当前用户、角色、权限 |
| POST | `/api/auth/logout` | 登录 | 销毁会话 |
| GET | `/api/auth/sessions` | 登录 | 本人在线会话列表 |
| DELETE | `/api/auth/sessions/{id}` | 登录 | 把指定会话踢下线 |
| POST | `/api/auth/mfa/setup` | 登录 | 生成 TOTP 密钥与 otpauth URI（不落库） |
| POST | `/api/auth/mfa/enable` | 登录 | 校验动态码后启用 MFA |
| POST | `/api/auth/mfa/disable` | 登录 | 密码 + 动态码校验后关闭 MFA |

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

未开启 MFA：

```json
{ "code": 0, "message": "ok", "data": { "mfaRequired": false, "user": { "id": 1, "username": "admin", "roles": ["ADMIN"], "permissions": ["system:user:list"] } } }
```

开启 MFA：

```json
{ "code": 0, "message": "ok", "data": { "mfaRequired": true } }
```

失败统一返回：

```json
{ "code": 401, "message": "用户名或密码错误" }
```

### POST /api/auth/login/mfa

```json
{ "code": "123456" }
```

成功返回与普通登录一致；验证窗口 5 分钟，最多 5 次。

## 用户

| 方法 | 路径 | 权限 |
|---|---|---|
| GET | `/api/system/users?page=1&size=10&keyword=` | `system:user:list` |
| GET | `/api/system/users/{id}` | `system:user:list` |
| POST | `/api/system/users` | `system:user:create` |
| PUT | `/api/system/users/{id}` | `system:user:update` |
| PUT | `/api/system/users/{id}/password` | `system:user:update` |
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
        "mfaEnabled": false,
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
| POST | `/api/orders/draft` | `order:create` | 新建暂存单据，返回 `id` |
| PUT | `/api/orders/{id}/draft` | `order:create` | 更新暂存单据（仅申请人、仅 DRAFT） |
| POST | `/api/orders/{id}/submit` | `order:create` | 提交暂存单据，进入审批流程 |
| DELETE | `/api/orders/{id}` | `order:create` | 删除暂存或已撤回单据 |
| POST | `/api/orders` | `order:create` | 直接创建并提交单据（兼容旧调用） |
| GET | `/api/orders?page=&size=&status=&orderType=` | `order:view` | 我的单据（含暂存），可按类型/状态过滤 |
| GET | `/api/orders/initiated?page=&size=&status=&orderType=` | `order:view` | 已发起（与“我的单据”同一数据集） |
| GET | `/api/orders/todo?page=&size=` | `order:view` | 待办：当前轮到我审批 |
| GET | `/api/orders/done?page=&size=` | `order:view` | 已办：我已处理过的单据 |
| GET | `/api/orders/{id}` | `order:view` | 详情（申请人/审批人/管理员可见） |
| POST | `/api/orders/{id}/approve` | `order:approve` | 通过 |
| POST | `/api/orders/{id}/reject` | `order:approve` | 驳回，意见必填 |
| POST | `/api/orders/{id}/withdraw` | `order:view` | 撤回，仅申请人 |

创建与暂存共用同一份请求体：

```json
{
  "title": "采购服务器与交换机",
  "orderType": "PURCHASE",
  "reason": "机房扩容",
  "invoiceNo": "FP20261213001",
  "items": [
    { "itemName": "服务器", "quantity": 2, "unitPrice": 4300 },
    { "itemName": "交换机", "quantity": 1, "unitPrice": 800 }
  ]
}
```

- `orderType` 取值 `PURCHASE`（采购）或 `EXPENSE_REIMBURSEMENT`（费用报销）。
- `items` 至少一条，金额由服务端按 `quantity × unitPrice` 汇总。
- 单据号 `orderNo` 由服务端生成，形如 `SO202612130012144D72`。
- 暂存可重复保存；提交后内容锁定，不再允许修改。

状态机：

```text
DRAFT → PENDING → APPROVED / REJECTED / WITHDRAWN
DRAFT / WITHDRAWN → 已删除
```

审批链路：部门主管 → 系统管理员。申请人本人是某一级审批人时，该级按规则跳过；
链路在提交时固化到 `work_effort_node` 与 `work_effort_party_assignment`，审批过程中主管变更不影响已有单据。

详情响应包含 `orderNo`、`totalAmount`、`items`（明细：`seqNo/itemName/quantity/unitPrice/amount`）、
`tasks`（每步：`stepNo/nodeName/assigneeName/status/comment/decidedAt`）与 `canApprove` / `canWithdraw`。

单据结构（表名复用 OFBiz 实体名）：
`order_header` 存身份与状态，内容在 `order_header_change`，行项目在 `order_item`；
流程运行在 `work_effort` / `work_effort_node`，人工待办在 `work_effort_party_assignment`，
操作流水追加到 `work_effort_status`。已提交单据不覆盖修改。

## 参考数据

只读接口，服务于单据查看与审批判断；参考层只由导入脚本写入，不提供写接口。
权限复用 `order:view`（参考数据不单独设权限码）。

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/api/reference/vendors?keyword=` | `order:view` | 供应商列表，按名称模糊搜索，最多 50 条 |
| GET | `/api/reference/invoices?vendorId=` | `order:view` | 该供应商的历史发票，按开票日期倒序，最多 50 条 |
| GET | `/api/reference/budgets?deptId=&periodCode=` | `order:view` | 部门某期间的生效预算；无记录时 `data=null` |
| GET | `/api/reference/policies?policyCode=` | `order:view` | 当前生效的制度版本；`policyCode` 为空时返回全部，最多 50 条 |

响应字段：

- 供应商：`id`、`vendorCode`、`name`、`normalizedName`、`status`、`isSynthetic`
- 发票：`id`、`invoiceNo`、`vendorId`、`amount`、`currency`、`invoiceDate`、`status`
- 预算：`id`、`deptId`、`periodCode`、`totalAmount`、`usedAmount`、`versionNo`、`status`
- 制度：`id`、`policyCode`、`title`、`versionNo`、`effectiveFrom`、`effectiveTo`、`status`、`sourceName`

## 流程定义

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/api/workflows` | `workflow:list` | 流程定义列表（含当前发布版本与节点数） |
| GET | `/api/workflows/{id}` | `workflow:list` | 流程定义详情：节点、审批人规则、流转 |
| POST | `/api/workflows/{id}/disable` | `workflow:update` | 停用流程定义 |

内置两份流程定义：`PURCHASE_DEFAULT`（采购申请）、`EXPENSE_DEFAULT`（费用报销），
节点为 `SUBMIT → DEPT_MANAGER → ADMIN → END`，审批人规则分别是“部门负责人”和“角色 ADMIN”。

单据提交时会锁定流程版本（`work_effort.flow_version_id`）并保存定义快照；
后续流程定义变更不影响已发起的单据。

## 错误码

| HTTP | code | 场景 |
|---|---|---|
| 400 | 400 | 参数校验失败、业务规则不满足 |
| 400 | 4002 | 需要图形验证码，或其校验失败 |
| 401 | 401 | 未登录、会话过期或已被踢下线、密码错误、MFA 失败 |
| 403 | 403 | 权限不足或 CSRF 校验失败 |
| 404 | 404 | 资源不存在 |
| 409 | 409 | 唯一约束冲突、存在关联引用 |
| 500 | 500 | 未预期异常（不返回堆栈） |
