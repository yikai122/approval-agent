# spring 与 agent 的集成契约

| 项目 | 内容 |
|---|---|
| 文档编号 | AI-INTEGRATION-001 |
| 版本 | v1.0 |
| 状态 | 生效 |
| 上游 | [README.md](./README.md)、[../scope/scope-integration.md](../scope/scope-integration.md) |
| 更新触发 | 调用方式、回调字段或鉴权方式变化 |

> 本册回答“spring 怎么调 agent、agent 怎么回写”。接口路径与字段最终以 [api.md](../api.md) 为准，本册只写交互语义与约束。

## 1 交互时序

```text
order 提交单据
  → integration 组装最小上下文
  → POST /agent/v1/reviews            （X-Idempotency-Key + 签名）
  ← 202 { reviewId }                  （受理，不等待模型）
  → agent 异步推理
  ← POST /api/integrations/agent/callback  （建议 + 证据 + reviewId）
  → order 写入“建议”字段
```

- 调用方不等待模型结果；受理失败直接降级。
- 回调失败由 agent 重试，spring 按幂等键去重。

## 2 调用契约

| 项 | 约定 |
|---|---|
| 方法/路径 | `POST /agent/v1/reviews`（内部接口，不暴露公网） |
| 幂等键 | `X-Idempotency-Key: {orderId}:{revisionId}` |
| 认证 | `X-Signature` + `X-Timestamp`，服务间独立凭据 |
| 请求体 | 单据类型、金额、明细摘要、申请人部门、主数据引用、`promptVersion` |
| 响应 | `202 { reviewId }`；4xx 表示请求不合法，不重试 |
| 超时 | 连接 5s、读取 5s（受理很快） |

请求体禁止包含：密码、完整收款账号、附件原文、无关个人信息。

## 3 回调契约

| 项 | 约定 |
|---|---|
| 方法/路径 | `POST /api/integrations/agent/callback` |
| 幂等键 | `reviewId` + 单据修订版本 |
| 字段 | `reviewId`、`decision`、`riskLevel`、`reasons`、`evidence`、`confidence`、`modelVersion`、`promptVersion` |
| 写回范围 | 只写建议与证据，不写单据状态与流程状态 |
| 版本校验 | 修订版本落后时丢弃，不覆盖新结论 |
| 响应 | 2xx 表示已接收；重复回调返回成功但不重复写入 |

## 4 幂等与去重

- 调用：同一幂等键重复请求返回已有 `reviewId`，不重复计费。
- 回调：按 `reviewId` + 修订版本去重；重复写回幂等。
- 建议版本落后于单据版本时丢弃，并记录原因。

## 5 超时与降级

| 情况 | spring 行为 |
|---|---|
| 受理超时 | 标记“无建议”，不重试到阻塞 |
| Agent 不可用 | 提交与审批正常，界面显示“暂无建议” |
| 回调超时 | agent 重试；超过上限进死信 |
| 长期不可用 | 熔断，写审计与日志 |

## 6 鉴权

- 服务间使用独立凭据，不复用用户会话。
- 凭据只放在环境变量，不提交仓库。
- 回调必须验签并校验时间戳，过期请求拒绝。
- 公网不直接暴露 agent；如需暴露，必须经 Nginx 限流与 TLS。

## 7 错误码

| 场景 | 返回 | 处理 |
|---|---|---|
| 幂等键缺失 | 400 | 调用方补齐 |
| 签名错误 | 401 | 不重试，告警 |
| 请求体字段缺失 | 400 | 不重试 |
| 模型超时/限流 | 202 后回调 `UNKNOWN` | 按无建议展示 |
| 回调版本落后 | 200 | 丢弃并记录 |

## 8 与范围文档的边界

本册只写技术契约；是否引入 Agent、引入到什么程度，见 [../scope/scope-integration.md](../scope/scope-integration.md)。Agent 不得自动终审，不得直连数据库。
