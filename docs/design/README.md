# 设计文档索引

| 项目 | 内容 |
|---|---|
| 版本 | v1.0 |
| 状态 | 生效 |
| 作用 | `docs/design/` 的统一入口 |

> 设计文档回答“怎么实现”：模型、表归属、算法、状态机、失败路径。它不做范围裁决（范围见 [../scope/](../scope/README.md)），字段级规格以 [../db-design.md](../db-design.md) 为准。

## 文档清单

| 文档 | 回答的问题 | 状态 |
|---|---|---|
| [org.md](./org.md) | 部门、岗位、角色与审批人规则怎么建模 | 设计稿 |
| [permission.md](./permission.md) | 权限码、资源树、数据范围怎么切与怎么落地 | 设计稿 |
| [audit.md](./audit.md) | 审计分几层、采集什么、查询与保留怎么做 | 设计稿 |
| [workflow-definition.md](./workflow-definition.md) | 流程定义、节点、条件与版本怎么配置 | 设计稿 |
| [workflow-schema-refactor.md](./workflow-schema-refactor.md) | 定义层与运行层如何重新划分 | 设计稿 |
| [reference-implementations.md](./reference-implementations.md) | 参考了哪些开源实现、借什么不借什么 | 调研记录 |
| [table-refactor.md](./table-refactor.md) | 目标表结构、全部表映射与迁移批次 | 目标结构 |

## 维护规则

1. 设计文档只写“怎么做”，不写“做不做”；范围结论一律放 `scope/`。
2. 字段级表结构以 `db-design.md` 与 Flyway 迁移为准，设计文档只引用。
3. 状态变化（草稿、已落地、废止）写进文档头部，不靠提交历史判断。
