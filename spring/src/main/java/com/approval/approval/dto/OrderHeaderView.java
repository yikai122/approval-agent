package com.approval.approval.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record OrderHeaderView(
        Long id,
        String orderNo,
        String title,
        String orderType,
        String reason,
        BigDecimal totalAmount,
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
        List<OrderItemView> items,
        List<OrderTaskView> tasks
) {
}
