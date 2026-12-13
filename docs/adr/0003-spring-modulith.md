# ADR-0003 引入 Spring Modulith 校验模块边界

| 项目 | 内容 |
|---|---|
| 状态 | 已采纳 |
| 日期 | 2026-12-13 |
| 相关 | [module-design.md](../module-design.md)、[ADR-0002](./0002-seven-modules.md) |

## 背景

7 模块划分完成后，边界仍只靠命名约定。旧代码已经证明：没有校验机制时，跨包依赖会在重构中悄悄长回来。Spring Boot 官方文档明确建议，需要按领域强制结构时使用 Spring Modulith。

## 决策

引入 Spring Modulith 1.4.14（与 Spring Boot 3.5 对齐），使用：

- `@ApplicationModule` 标注 7 个模块，`common`、`platform` 为 `OPEN`；
- `@NamedInterface("contract")` 标注各模块的对外契约包；
- `ModuleStructureTest` 调用 `ApplicationModules.of(ApprovalApplication.class).verify()`；
- 骨架阶段测试标 `@Disabled`，模块与契约迁完后启用。

## 后果

- 模块依赖无环、不访问其他模块内部包，会在构建期直接失败。
- 新增任何顶层包都会自动成为模块，必须显式声明依赖，不能随手建 `util`、`tmp`。
- 空模块或只有 `package-info` 的模块可能需要调整测试粒度，迁移期先保持禁用。
- 版本与 Boot 3.5 绑定，升级 Boot 大版本时需同步升级 Modulith。

## 备选方案

| 方案 | 不采用的原因 |
|---|---|
| 只用 ArchUnit | 能写规则，但不能自动把“模块根包 = API、子包 = 内部”识别出来，规则要手写维护 |
| 不引入工具，靠代码评审 | 已经失败过一次；评审无法覆盖 200+ 文件的 import 变化 |
| 拆 Maven 多模块强制依赖 | 见 [ADR-0001](./0001-modular-monolith.md)，构建成本高于收益 |
