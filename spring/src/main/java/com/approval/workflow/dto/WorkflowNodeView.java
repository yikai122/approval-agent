package com.approval.workflow.dto;

import java.util.List;

public record WorkflowNodeView(
        String nodeCode,
        String nodeType,
        String name,
        Integer order,
        List<WorkflowAssigneeView> assignees
) {
}
