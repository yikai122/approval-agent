package com.approval.approval.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 单据详情/列表视图。payeeAccount 一律返回脱敏值（****+后 4 位），完整账号不出接口。
 */
public record OrderHeaderView(
        Long id,
        String orderNo,
        String title,
        String orderType,
        String reason,
        BigDecimal totalAmount,
        BigDecimal amountExTax,
        BigDecimal taxAmount,
        String status,
        String documentStatus,
        Long applicantId,
        String applicantName,
        Long deptId,
        String deptName,
        Integer currentStep,
        Integer totalSteps,
        Long currentApproverId,
        String currentApproverName,
        OffsetDateTime submittedAt,
        OffsetDateTime finishedAt,
        boolean canApprove,
        boolean canWithdraw,
        // ---- 通用业务字段 ----
        String invoiceNo,
        LocalDate invoiceDate,
        Long budgetId,
        String costCenter,
        String projectCode,
        String paymentMethod,
        String urgency,
        Integer attachmentCount,
        String relatedOrderNo,
        // ---- 采购专属 ----
        Long vendorId,
        String vendorName,
        String purchaseMode,
        LocalDate expectArrivalDate,
        String contractNo,
        String paymentTerms,
        // ---- 费用报销专属 ----
        String expenseCategory,
        LocalDate expenseDate,
        String payeeName,
        String payeeAccount,
        String reimbursementType,
        BigDecimal loanOffsetAmount,
        List<OrderItemView> items,
        List<OrderTaskView> tasks
) {
}
