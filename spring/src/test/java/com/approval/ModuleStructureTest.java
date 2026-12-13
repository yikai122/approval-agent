package com.approval;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * 模块结构校验：模块依赖无环、不访问其他模块的内部子包。
 *
 * <p>当前处于骨架阶段：7 个模块只有 package-info，契约与实现尚未迁入。
 * 迁移完成后去掉 {@link Disabled}，让结构违规在构建期直接失败。
 */
class ModuleStructureTest {

    @Test
    @Disabled("骨架阶段：契约与实现迁移完成后再启用")
    void 模块结构无环且不越界() {
        ApplicationModules.of(ApprovalApplication.class).verify();
    }
}
