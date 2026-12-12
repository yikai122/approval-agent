package com.approval.approval.dto;

import java.time.OffsetDateTime;

public record ApprovalStepView(
        Integer stepNo,
        String stepName,
        Long approverId,
        String approverName,
        String status,
        String comment,
        OffsetDateTime decidedAt
) {
}
