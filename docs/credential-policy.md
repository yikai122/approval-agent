# 账号与密码校验规则

| 项目 | 内容 |
|---|---|
| 文档 | 账号与密码校验规则（仓内规格） |
| 版本 | v1.0 |
| 日期 | 2026-12-13 |
| 实现 | `com.approval.system.validation.CredentialPolicy` |
| 状态 | 基础规则已实现；密码历史与强制改密为 V27/V28 规划 |

> 规则不自创：长度、字符集与黑名单口径取自 OWASP ASVS 2.1、NIST SP 800-63B 与 passay 的规则分类，长度量级对齐 RuoYi。本文记录“为什么这么定”和“与之前差在哪”。

## 1 规则表

| 对象 | 规则 | 来源 |
|---|---|---|
| 用户名 | 3–32 位；仅字母、数字、下划线、点、中划线 | 长度量级对齐 RuoYi `@Length(min=2,max=30)`；字符集沿用项目既有约定 |
| 密码长度 | 12–128 位 | OWASP ASVS 2.1.1（≥12）、2.1.2（允许 ≥64，超过 128 拒绝） |
| 密码字符 | 允许空格与 Unicode；不做大小写/数字/符号强制 | ASVS 2.1.3、2.1.4、2.1.9 |
| 密码黑名单 | 不得为常见弱口令 | ASVS 2.1.7；对应 passay `DictionaryRule` |
| 密码与用户名 | 不得包含用户名（忽略大小写） | 对应 passay `UsernameRule` |
| 密码重复 | 不得全部为同一字符 | 对应 passay `RepeatCharacterRegexRule` |
| 密码空白 | 首尾不得有空白；中间允许 | ASVS 2.1.3 允许空格，首尾属输入错误 |
| 不可见字符 | 密码、用户名、昵称拒绝控制字符与 U+FFFD | 客户端编码错误会产生替换符，放任入库会得到看不见的乱码账号 |
| 昵称 | 去首尾空白；1–32 字符；允许中英文 | 长度量级对齐 RuoYi `@Size(max=30)` |

## 2 与之前实现的差异

| 项 | 之前 | 现在 |
|---|---|---|
| 用户名长度 | 3–64 | 3–32 |
| 密码检查 | 只校验长度 12–128 | 长度 + 首尾空白 + 常见口令 + 包含用户名 + 全同字符 + 控制字符 |
| 昵称 | 只校验 ≤64 | 去空白 + ≤32 + 拒绝不可见字符 |
| 密码重置 | 只校验长度 | 与创建同一套规则（按该用户用户名做包含检查） |

## 3 为什么不用 passay 依赖

passay 提供 `LengthRule`、`DictionaryRule`、`UsernameRule`、`RepeatCharacterRegexRule` 等现成规则，与本实现一一对应。当前规则集很小（6 条），引入依赖的收益主要在“规则组合与错误信息本地化”，代价是新增一个运行时依赖与版本维护面。

按 `AGENTS.md` 的依赖约定，暂不引入；**当规则需要组合配置、多语言错误信息或密码生成器时，再评估引入 passay**，届时把 `CredentialPolicy` 内部改为调用其 `PasswordValidator`，对外行为不变。

## 4 生效范围

- `POST /api/system/users`：创建用户时校验用户名、密码、昵称
- `PUT /api/system/users/{id}/password`：重置密码时校验密码（按目标用户用户名）
- `PUT /api/system/users/{id}`：更新昵称时规范化并校验
- `PUT /api/auth/password`：自助改密时校验当前密码与新密码（按当前用户用户名）

### 4.1 历史密码

- `sys_password_history` 保留每用户最近 5 次 BCrypt 哈希。
- 创建、重置、自助改密都先写历史；新密码与最近 5 次任一匹配则拒绝。
- 历史表只追加，超过 5 条由服务层清理；不保存明文，不提供查询接口。

### 4.2 强制改密

- 管理员重置密码后置 `must_change_password = true`。
- 登录响应返回 `passwordChangeRequired = true`；除 `PUT /api/auth/password` 与登出外，其它接口返回 403。
- 改密成功后清空标记、写 `password_updated_time`，并吊销该用户其它会话。
- 默认不做周期过期；需要 90 天过期时以配置开启，不改变上述规则。

历史账号不受影响：密码已 BCrypt 存储，不做回溯校验；下次改密时套用新规则。

## 5 验收

1. 创建用户时，弱口令（如 `password1234`）、含用户名的密码、全同字符密码被拒绝。
2. 含空格的密码与含中文的密码被接受（ASVS 2.1.3、2.1.4）。
3. 昵称含 `U+FFFD` 或控制字符时被拒绝，并返回可读错误。
4. 用户名长度 2 位或 33 位被拒绝，3–32 位通过。
5. 自助改密必须校验当前密码；改回最近 5 次内的密码被拒绝。
6. 管理员重置后首次登录只能改密或登出，改密后其它会话失效。
7. `mvn test` 中 `CredentialPolicyTest` 全绿。

## 6 参考

- OWASP ASVS 2.1 Password Security：<https://cornucopia.owasp.org/taxonomy/asvs-4.0.3/02-authentication/01-password-security>
- OWASP ASVS 2.1 条目说明：<https://owasp-aasvs4.readthedocs.io/en/latest/V2.1.html>
- passay 规则清单：<https://www.passay.org/reference/>
- RuoYi 注解校验用法：<https://doc.ruoyi.vip/ruoyi/document/htsc.html>
