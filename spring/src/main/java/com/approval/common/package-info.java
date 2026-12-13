/**
 * 内核契约：全系统共享的最小数据结构与异常，不含业务规则，不依赖 Web 与 Security。
 *
 * <p>只允许被其他模块依赖，不允许依赖任何其他模块。
 */
@ApplicationModule(type = ApplicationModule.Type.OPEN)
package com.approval.common;

import org.springframework.modulith.ApplicationModule;
