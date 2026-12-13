/**
 * 主数据：供应商、预算、政策、发票，以只读方式提供给单据域。
 *
 * <p>对外只暴露 {@code contract} 包；不写单据，不做审批。
 */
@ApplicationModule
package com.approval.masterdata;

import org.springframework.modulith.ApplicationModule;
