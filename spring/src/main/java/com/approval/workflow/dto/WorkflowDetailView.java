package com.approval.workflow.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record WorkflowDetailView(
        Long id,
        String code,
        String name,
        String requestType,
        Integer status,
        String description,
        Integer versionNo,
        String versionStatus,
        OffsetDateTime publishedAt,
        List<WorkflowNodeView> nodes,
        List<WorkflowTransitionView> transitions
) {
    public record WorkflowTransitionView(
            String fromNodeCode,
            String toNodeCode,
            String conditionType,
            Integer priority
    ) {
    }
}
