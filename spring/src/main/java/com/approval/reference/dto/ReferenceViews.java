package com.approval.reference.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 参考数据只读视图。金额用 BigDecimal，日期用 LocalDate，与表结构一致。
 */
public final class ReferenceViews {

    private ReferenceViews() {
    }

    public record Vendor(Long id, String vendorCode, String name, String normalizedName,
                         Integer status, Boolean isSynthetic) {
    }

    public record Invoice(Long id, String invoiceNo, Long vendorId, BigDecimal amount,
                          String currency, LocalDate invoiceDate, String status) {
    }

    public record Budget(Long id, Long deptId, String periodCode, BigDecimal totalAmount,
                         BigDecimal usedAmount, Integer versionNo, Integer status) {
    }

    public record Policy(Long id, String policyCode, String title, Integer versionNo,
                         LocalDate effectiveFrom, LocalDate effectiveTo, Integer status,
                         String sourceName) {
    }
}
