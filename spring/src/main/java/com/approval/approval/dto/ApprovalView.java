package com.approval.approval.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record ApprovalView(
        Long id,
        String title,
        String category,
        String content,
        BigDecimal amount,
        String status,
        Long applicantId,
        String applicantName,
        Long departmentId,
        String departmentName,
        Integer currentStep,
        Integer totalSteps,
        Long currentApproverId,
        String currentApproverName,
        OffsetDateTime submittedAt,
        OffsetDateTime finishedAt,
        boolean canApprove,
        boolean canWithdraw,
        List<ApprovalStepView> steps
) {
}
