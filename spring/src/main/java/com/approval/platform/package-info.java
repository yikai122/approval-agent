/**
 * 技术平台：持久化、Web 基础设施、审计、字典与系统参数。
 *
 * <p>只依赖 {@code common}，不依赖任何业务模块。需要当前操作人时通过
 * {@code platform.spi.CurrentActorProvider} 反转获取，由 {@code identity} 提供实现。
 */
@ApplicationModule(type = ApplicationModule.Type.OPEN)
package com.approval.platform;

import org.springframework.modulith.ApplicationModule;
