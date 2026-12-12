package com.approval.workflow.dto;

public record WorkflowAssigneeView(
        String ruleType,
        String ruleTypeText,
        Long sourceId,
        String sourceName
) {
}
