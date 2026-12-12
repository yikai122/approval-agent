package com.approval.approval.dto;

import java.time.OffsetDateTime;

public record OrderTaskView(
        Integer stepNo,
        String nodeName,
        Long assigneeId,
        String assigneeName,
        String status,
        String comment,
        OffsetDateTime decidedAt
) {
}
