# 组织、角色与人员设计

| 项目 | 内容 |
|---|---|
| 文档 | 组织、角色与人员设计（仓内规格） |
| 版本 | v1.1 |
| 日期 | 2026-12-13 |
| 状态 | 设计稿；V22 已落地部门与角色种子，人员仍由管理员创建；部门多级、数据范围与权限树按 V27–V29 规划实施 |
| 上游 | `docs/db-design.md`（表结构）、`docs/security.md`（认证与会话） |
| 下游 | 组织种子迁移、流程定义新版迁移、开发库重置脚本 |

> 本文只回答"引入哪些部门、每个部门有哪些人、谁审谁"。表结构变更以本文第 6 节清单落地为 Flyway 迁移；完成状态以迁移与测试为准，不以本文为准。

## 1 目的与边界

### 1.1 目的

当前库里只有一个启动时创建的管理员账号，没有部门、没有多部门人员，两条流程的审批人只能解析到"第一个可用用户"和"申请人部门的主管字段"。本文把组织与人员固定下来，让两条审批流程有真实的审批链可跑：

- 采购申请：申请人 → 本部门主管 → 财务 → 结束
- 费用报销：申请人 → 本部门主管 → 财务 → 结束

### 1.2 边界

- **范围内**：部门树（现有种子两级，模型最多五级）与 `parent_id`/`ancestors`/`level`、部门启停与联系方式、四个角色及其权限码、岗位字典 `sys_post`/`sys_user_post`、角色启停与数据范围、6 个部门种子、示例人员清单、审批人规则映射、开发库清理与重建步骤、实施所需的迁移清单。
- **范围外**：加签/并签/或签、`WorkflowRuntimeService` 的结构重构与幂等语义、金额分支、多组织与多租户、真实企业组织数据、岗位参与授权或审批人解析。
- **复用原则**：不新建第二套组织模型。部门、角色、人员全部落在既有 `sys_dept`、`sys_role`、`sys_user`、`sys_user_role`、`sys_role_permission`，仅给 `sys_dept` 新增一列。

## 2 组织模型

采用**树形**结构：现有种子仍是两级——一级为总经办，二级为五个职能部门；模型最多支持五级，用 `ancestors` 保存祖先路径、`level` 保存层级。层级只用于组织展示、数据范围与“部门归属”，**不用于审批人递归解析**。

```text
总经办（HQ，parent = NULL）
├── 采购部（PROC）
├── 财务部（FIN）
├── 信息部（IT）
├── 行政部（ADM）
└── 法务部（LEG）
```

- 根部门 `parent_id` 为 `NULL`，`ancestors = '0'`，`level = 1`。
- 子部门 `parent_id` 指向父部门，`ancestors = 父.ancestors + ',' + 父.id`，`level = 父.level + 1`，最大 5 级。
- 现有种子仍是两级：二级部门 `parent_id` 指向总经办。
- **审批人不跨级递归**：`DEPT` 规则只取申请人**本人所在部门**的 `manager_id`；总经办人员提交时取总经理，不向上查找。
- 部门 `status = 1` 时不可新增用户、不可作为新单据部门；已有用户保留，但审批 `DEPT` 规则阻断并记录原因。

## 3 部门清单

| 编码 | 名称 | 上级 | 主管 | 职责 | 人数 |
|---|---|---|---|---|---|
| `HQ` | 总经办 | —（一级） | 张伟（总经理） | 公司级审批、跨部门协调 | 3 |
| `PROC` | 采购部 | `HQ` | 李强（采购主管） | 采购申请、供应商与合同对接 | 3 |
| `FIN` | 财务部 | `HQ` | 王芳（财务经理） | 预算、费用报销、付款审核 | 3 |
| `IT` | 信息部 | `HQ` | 陈晨（IT 主管） | 系统与办公设备采购需求 | 3 |
| `ADM` | 行政部 | `HQ` | 赵敏（行政主管） | 办公用品、差旅与行政费用 | 3 |
| `LEG` | 法务部 | `HQ` | 刘洋（法务主管，示例） | 合同与合规审查 | 3 |

约束：

- `sys_dept.manager_id` 必须指向本部门内在职（`status = 0`）、未删除的用户。
- 部门编码全局唯一（现有 `uq_sys_dept_code`，部分索引 `where is_deleted = false`）。
- 部门主管**同时**挂 `MANAGER` 角色；财务部三人额外挂 `FINANCE` 角色。
- 不允许出现"部门无主管"的状态；确需临时空缺时，先把 `manager_id` 指向部门内其他在职用户。
- 部门层级不得超过 5 级；`parent_id` 不得指向自身或子树，环检测由服务层保证。

> 表中「主管」是演示时的建议人选，**不是种子数据**。部门种子只建部门，`manager_id` 初始为 `NULL`，等对应用户创建后再回填（见 5.2）。

## 4 角色与权限码

四个角色，复用既有 `sys_permission.code`；权限码清单与资源树以 [permission-design.md](./permission-design.md) 4.2 为准，V29 统一后共 44 个。

| 角色编码 | 名称 | 说明 | 状态/数据范围 | 权限码 |
|---|---|---|---|---|
| `ADMIN` | 系统管理员 | 仅 `admin` 账号使用，不参与业务审批链 | `built_in = true`，`ALL` | 全部 44 个 |
| `MANAGER` | 部门主管 | 处理本部门节点的审批任务 | 启用，`DEPT_AND_CHILD` | `approval:order:view`、`approval:order:approve`、`workflow:list` |
| `FINANCE` | 财务人员 | 处理财务审批节点 | 启用，`ALL` | `approval:order:view`、`approval:order:approve`、`workflow:list` |
| `STAFF` | 普通员工 | 发起单据、查看本人单据 | 启用，`SELF` | `approval:order:create`、`approval:order:view` |

`ADMIN` 的权限码为 44 个全集，逐条清单见 [permission-design.md](./permission-design.md) 4.2；此处不再重复，避免两处清单漂移。

现有 `USER` 角色已由 V22 并入 `STAFF` 后删除，不再保留。

> `sys_role` 在 V25 已增加 `status`，V27 再补 `built_in` 与 `data_scope`：停用角色立即失去授权，`built_in = true` 的 `ADMIN` 不可停用/删除/改码。

## 5 人员与部门的关系

### 5.1 关系由外键承担，不预置人员

人员**不进种子迁移**，由管理员在系统里创建。用户与部门的关系已经是外键，不需要新建关联表：

| 关系 | 外键 | 方向 |
|---|---|---|
| 用户属于哪个部门 | `sys_user.dept_id` → `sys_dept.id` | 多对一，可空 |
| 部门主管是谁 | `sys_dept.manager_id` → `sys_user.id` | 多对一，可空 |

两条外键都已存在（V2 建、V7 改名）。V26 另加两张组织表：

| 关系 | 表/外键 | 方向 |
|---|---|---|
| 用户有哪些岗位 | `sys_user_post(user_id, post_id)` | 多对多 |
| 岗位字典 | `sys_post` | 独立字典，仅组织属性 |
| 角色可查哪些部门 | `sys_role_dept(role_id, dept_id)` | 多对多，仅 `data_scope = CUSTOM` |

岗位不参与授权与审批人解析；它只影响人员展示与后续组织报表。

### 5.2 创建顺序（受外键约束）

```text
1. 种子迁移：创建 6 个部门（manager_id = NULL）+ 4 个角色 + 权限绑定 + 可选岗位
2. 启动：AdminInitializer 创建 admin（此时 sys_user 为空，条件成立）
3. 管理员建用户：POST /api/system/users，带 departmentId、roleIds、postIds
4. 回填主管：PUT /api/system/departments/{id}，把 managerId 指向该部门的 MANAGER 用户
```

顺序不能反：主管是外键，必须先有用户才能回填；用户又要先有部门才能挂 `dept_id`。

### 5.3 示例人员（演示参考，不是种子）

下面 18 人是演示时建议创建的清单，**不是迁移数据**。账号名由系统随机生成（普通网络账号），表中的 `hq.mgr` 之类只是占位示意，实际创建时用户名为随机串；部门归属只靠 `sys_user.dept_id` 外键，不额外建关联表。

| 占位名 | 姓名 | 部门 | 角色 | 岗位 |
|---|---|---|---|---|
| `hq.mgr` | 张伟 | 总经办 | `MANAGER` | 总经理 |
| `hq.staff1` | 孙磊 | 总经办 | `STAFF` | 副总经理 |
| `hq.staff2` | 周雨 | 总经办 | `STAFF` | 运营专员 |
| `proc.mgr` | 李强 | 采购部 | `MANAGER` | 采购主管 |
| `proc.staff1` | 吴涛 | 采购部 | `STAFF` | 采购专员 |
| `proc.staff2` | 郑洁 | 采购部 | `STAFF` | 采购专员 |
| `fin.mgr` | 王芳 | 财务部 | `MANAGER` + `FINANCE` | 财务经理 |
| `fin.staff1` | 冯静 | 财务部 | `FINANCE` | 会计 |
| `fin.staff2` | 何俊 | 财务部 | `FINANCE` | 出纳 |
| `it.mgr` | 陈晨 | 信息部 | `MANAGER` | IT 主管 |
| `it.staff1` | 许航 | 信息部 | `STAFF` | 应用管理员 |
| `it.staff2` | 邓超 | 信息部 | `STAFF` | 运维工程师 |
| `adm.mgr` | 赵敏 | 行政部 | `MANAGER` | 行政主管 |
| `adm.staff1` | 罗娜 | 行政部 | `STAFF` | 行政专员 |
| `adm.staff2` | 曹阳 | 行政部 | `STAFF` | 前台 |
| `leg.mgr` | 刘洋 | 法务部 | `MANAGER` | 法务主管 |
| `leg.staff1` | 韩雪 | 法务部 | `STAFF` | 法务专员 |
| `leg.staff2` | 谢楠 | 法务部 | `STAFF` | 合同专员 |

统计：6 名 `MANAGER`、3 名 `FINANCE`（含 `fin.mgr` 双角色）、9 名 `STAFF`；共 19 条用户-角色绑定。

约束与规则：

- `admin` 账号由 `AdminInitializer` 启动时创建，**不归属任何部门、不参与审批链**，用户名不得与示例冲突。
- 业务账号的密码由管理员创建时设置（BCrypt strength 12），演示账号单独发放，不公开通用默认密码。
- 演示数据必须显式标记为合成组织，不得表述为真实企业组织。

## 6 审批人规则映射

> 本节描述的是**默认内置流程**。流程已改为可配置（见 [workflow-config-design.md](./workflow-config-design.md)），管理员可以增删节点、改金额分支、换审批人；下面的链只是初始种子。

两条流程的审批链相同，区别只在节点名称与单据类型。

### 6.1 节点与规则

| 流程 | 节点 | 节点类型 | 审批人规则 | 解析结果 |
|---|---|---|---|---|
| 采购申请 `PURCHASE_DEFAULT` | `SUBMIT` | 提交 | — | 申请人 |
| 采购申请 `PURCHASE_DEFAULT` | `DEPT_MANAGER` | 人工审批 | `DEPT`（`source_id = NULL`） | 申请人**所在部门**的 `manager_id` |
| 采购申请 `PURCHASE_DEFAULT` | `FINANCE` | 人工审批 | `ROLE`（`source_id = 财务部角色的 id`） | `FINANCE` 角色下的用户 |
| 采购申请 `PURCHASE_DEFAULT` | `END` | 结束 | — | — |
| 费用报销 `EXPENSE_DEFAULT` | 同上四个节点 | 同上 | 同上 | 同上 |

### 6.2 解析示例

| 申请人 | 部门 | 第一节点审批人 | 第二节点审批人 |
|---|---|---|---|
| `proc.staff1`（吴涛） | 采购部 | `proc.mgr`（李强） | `FINANCE` 角色 |
| `it.staff2`（邓超） | 信息部 | `it.mgr`（陈晨） | `FINANCE` 角色 |
| `fin.staff1`（冯静） | 财务部 | `fin.mgr`（王芳） | `FINANCE` 角色 |
| `hq.mgr`（张伟） | 总经办 | 总经理本人 | `FINANCE` 角色 |

### 6.3 两个必须写清的语义

1. **DEPT 规则不递归**：只取申请人所在部门自身的 `manager_id`。若该部门 `manager_id` 为空或对应用户不可用，节点**阻断**并记录原因，**不回落管理员**（与现有"回落管理员"的实现相反，实施时必须改）。
2. **FINANCE 规则的展开**：目标语义是财务部全体人员各生成一条任务，按 `ANY` 任一人通过即推进。**当前审批人解析每节点只返回一个人**，因此在该能力落地前，财务节点只会落到财务部第一个可用用户。这是已知差距，不在本文范围内修复，实施时必须在流程定义里标注。

## 7 数据清理与重建

### 7.1 白名单

| 处置 | 表 |
|---|---|
| **清空后按种子重建** | `sys_permission`、`sys_role`、`sys_role_permission`、`sys_dept` |
| **清空后由管理员创建** | `sys_user`（全清，`admin` 由启动器重建）、`sys_user_role` |
| **清空** | 单据、流程运行、流程定义、参考数据、审计 |

> `sys_user` 全清空后，`AdminInitializer` 会在下次启动重新创建 `admin`；前提是 `ADMIN` 角色已由种子重建，否则启动直接失败。业务用户不进种子，由管理员按 5.3 节创建。

### 7.2 两种清理方式

**方案 A（推荐）：重建 schema，让 Flyway 从 V1 重跑。**

只删数据不行——`sys_role`、`sys_permission`、流程定义都是 V1/V2/V12 的种子，迁移只会执行一次，删掉后不会自己回来。要真正"清空重建"，必须连 `flyway_schema_history` 一起清掉：

```sql
drop schema public cascade;
create schema public;
```

重启应用后 Flyway 会重新执行 V1–V18 以及新增的 V19+，角色、权限、部门、流程定义全部回到初始状态；`admin` 由 `AdminInitializer` 创建。

**前置条件与风险**：

- 新增的组织种子迁移必须**先写好**，否则重跑后没有部门、没有新角色。
- 执行前确认 `approval_app`、`approval_ro` 在重建后仍有权限：依赖 V1 的授权语句或 `ALTER DEFAULT PRIVILEGES`，重建 schema 后需实际验证一次连接。
- 仅限开发与演示库；执行前必须备份。

**方案 B：逐表删除。** 适用于不能重建 schema 的环境。但**删除后必须由脚本自己把角色、权限、部门重新插回去**，不能指望迁移重跑。

#### 7.2.1 逐表删除顺序（方案 B）

按"先子表、后父表；先置空指针、再删父表"执行：

```text
1.  approval_agent_node_round
2.  approval_job
3.  work_effort_status
4.  work_effort_party_assignment
5.  work_effort_node
6.  work_effort
7.  order_item
8.  update order_header set current_change_id = null
9.  order_header_change
10. order_header
11. workflow_participant
12. workflow_transition
13. workflow_activity
14. workflow_process
15. workflow_package
16. approval_ref_invoice
17. approval_ref_budget
18. approval_ref_policy
19. approval_ref_vendor
20. sys_audit_log（可选，仅演示库）
21. delete from sys_user_role
22. delete from sys_role_permission
23. update sys_user set dept_id = null
24. delete from sys_user          -- 全清；`admin` 由 AdminInitializer 在下次启动重建
25. delete from sys_role
26. delete from sys_permission
27. delete from sys_dept
```

执行后重建顺序：`sys_dept`（种子）→ 启动创建 `admin` → 管理员创建用户并挂角色/岗位 → 回填 `sys_dept.manager_id` → 流程定义（种子）→ 参考数据（如需要）。

> V26+ 新增的 `sys_post`、`sys_user_post`、`sys_role_dept`、`sys_login_log`、`sys_password_history`、`sys_user_session` 也要按“先子表后父表”清空；顺序见 [permission-design.md](./permission-design.md) 第 7 节。

### 7.3 脚本归属

清理脚本**不进 Flyway**（否则每次部署都会清库）。放在 `deploy/` 下作为开发/演示库的运维脚本，文件名建议 `deploy/reset-demo-data.sql`，并在部署文档里注明"仅限开发与演示环境、执行前必须备份"。方案 A 的脚本只有两行 SQL，风险全在"重建后授权是否还在"；方案 B 的脚本必须自带角色、权限、部门的重建语句。

## 8 实施清单

V22 已完成部门与角色种子；下表保留其落地记录。企业权限基线的 V27–V29 见 [permission-design.md](./permission-design.md) 第 7 节，本节不重复迁移细节。

按顺序执行，每步一条迁移或一个脚本，一次提交只做一件事。**顺序很重要**：先完成第 1–5 步的迁移，再执行第 6 步的重置；否则重跑后没有部门、没有角色，应用起不来。

| 序号 | 变更 | 类型 | 状态 |
|---|---|---|---|
| 1 | `sys_dept.parent_id` | 迁移 | V22 已执行 |
| 2 | 新增角色 `MANAGER` / `FINANCE` / `STAFF` 及权限绑定 | 迁移 | V22 已执行 |
| 3 | `USER` 角色并入 `STAFF` | 迁移 | V22 已执行 |
| 4 | 部门种子：6 个部门（`manager_id` 为 `NULL`） | 迁移 | V22 已执行 |
| 5 | 流程定义新版：`DEPT_MANAGER` → `FINANCE` | 迁移 | V23 已执行 |
| 6 | 开发库重置脚本 | 运维脚本 | 见 7.3 |
| 7 | 部门 `ancestors`/`level`、角色 `data_scope`/`built_in`/`sort` | 迁移 | V27 规划 |
| 8 | 权限资源树与权限码统一命名 | 迁移 | V27/V29 规划 |

### 8.1 `sys_dept` 层级字段定义

| 项 | 定义 |
|---|---|
| 类型 | `parent_id bigint` 可空；`ancestors varchar(500)` 非空；`level smallint` 非空 |
| 根部门 | `parent_id = NULL`，`ancestors = '0'`，`level = 1` |
| 子部门 | `ancestors = 父.ancestors || ',' || 父.id`，`level = 父.level + 1` |
| 外键 | `fk_sys_dept_parent_id` → `sys_dept(id)`，`ON DELETE RESTRICT` |
| 索引 | `ix_sys_dept_parent (parent_id) where is_deleted = false`、`ix_sys_dept_ancestors (ancestors) where is_deleted = false` |
| 检查 | `ck_sys_dept_parent_not_self (parent_id <> id)`、`ck_sys_dept_level (level between 1 and 5)` |
| 环检测 | 数据库无法用普通约束阻止多级环，由种子脚本与接口保证：写入前校验 `parent_id` 不在自身子树内 |

> 已发布的 V1–V26 不得修改；`parent_id` 已在 V22 建，`ancestors`/`level` 只能通过 V27 新增列与回填。

## 9 待确认事项

| # | 事项 | 选项 | 建议 |
|---|---|---|---|
| 1 | 示例账号如何产生 | 管理员在界面手工创建 / 提供可选脚本一键生成 18 个 | 手工创建，脚本可选 |
| 2 | 财务节点是否等审批人展开能力落地 | 先单用户上线 / 等展开能力 | 先单用户，流程定义里标注 |
| 3 | 是否引入金额分支（金额阈值决定是否加总经理节点） | 本轮不做 / 引入 | 本轮不做 |
| 4 | 岗位是否参与审批人规则 | 不参与 / 新增 `POST` 规则 | 本轮不参与 |

## 10 验收标准

1. 6 个部门的 `code`、`name`、`parent` 与第 3 节一致，`parent_id` 关系构成两级树且无环；V27 后 `ancestors`/`level` 回填正确。
2. 种子重建后 6 个部门存在且 `manager_id` 为 `NULL`；管理员创建的示例账号，其 `dept_id`、`sys_user_role`、`sys_user_post` 绑定与 5.3 节一致；每部门最多 1 名 `MANAGER`。
3. 4 个角色的权限码均在 [permission-design.md](./permission-design.md) 4.2 清单内，且每个权限码都能在 `sys_permission` 中查到；`ADMIN` 拥有全部 44 个。
4. 采购申请与费用报销提交后，第一节点任务落在申请人所在部门的主管；第二节点落在 `FINANCE` 角色可用用户上。
5. 部门无主管或部门停用时，节点阻断并记录原因，而不是静默回落管理员。
6. 执行重置并重启后：Flyway 全量重跑成功，6 个部门、4 个角色、44 个权限码存在，`sys_user` 只有启动器创建的 `admin`，其余业务表为空。
7. 文档内相对链接可解析；与 `docs/db-design.md`、`docs/permission-design.md` 的冲突以"待实施项"标注，不静默改写既有表结构。
