package com.approval.approval.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record ApprovalView(
        Long id,
        String requestNo,
        String title,
        String requestType,
        String content,
        BigDecimal amount,
        String status,
        String documentStatus,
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
        List<ApprovalLineView> lines,
        List<ApprovalStepView> steps
) {
}
