package com.approval.workflow.dto;

import java.time.OffsetDateTime;

public record WorkflowSummaryView(
        Long id,
        String code,
        String name,
        String requestType,
        Integer status,
        String description,
        Integer versionNo,
        OffsetDateTime publishedAt,
        int nodeCount
) {
}
