# 历史审计归档

| 项目 | 内容 |
|---|---|
| 版本 | v1.0 |
| 状态 | 历史记录 |
| 作用 | 按日期归档模块审计报告 |

> 本目录只记录**当时**的结论、证据与待办，不作为现行契约，也不参与验收。实现状态以代码、测试与迁移为准；文档结构变化后，报告里的旧路径可能已失效，保留原样以便追溯。

## 报告清单

| 报告 | 审计对象 | 日期 |
|---|---|---|
| [2026-12-13-auth.md](./2026-12-13-auth.md) | 认证、会话、验证码与锁定 | 2026-12-13 |
| [2026-12-13-system.md](./2026-12-13-system.md) | 用户、组织、角色、权限与数据范围 | 2026-12-13 |
| [2026-12-13-audit.md](./2026-12-13-audit.md) | 审计采集、查询、导出与保留 | 2026-12-13 |

## 旧路径映射

历史报告写于目录重组之前，文中路径按当时结构。对应关系：

| 报告中的旧路径 | 现行位置 |
|---|---|
| `docs/auth-module-audit-2026-12-13.md` | `docs/audits/2026-12-13-auth.md` |
| `docs/sys-audit-2026-12-13.md` | `docs/audits/2026-12-13-system.md` |
| `docs/audit-module-audit-2026-12-13.md` | `docs/audits/2026-12-13-audit.md` |
| `docs/audit-design.md` | `docs/design/audit.md` |
| `docs/org-design.md` | `docs/design/org.md` |
| `docs/permission-design.md` | `docs/design/permission.md` |
| `docs/workflow-config-design.md` | `docs/design/workflow-definition.md` |
| `docs/credential-policy.md` | 已并入 `docs/security.md` §3.4 |

## 维护规则

1. 只追加，不改写历史结论。
2. 新审计按 `YYYY-MM-DD-<module>.md` 命名。
3. 审计中确认要长期保留的结论，迁入 `design/` 或 `scope/` 后再在原报告标注去向。
