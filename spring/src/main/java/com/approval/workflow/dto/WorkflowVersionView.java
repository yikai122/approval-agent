package com.approval.workflow.dto;

import java.util.List;

/**
 * 指定版本的流程定义视图，供设计页编辑草稿。
 */
public record WorkflowVersionView(
        Long versionId,
        Long flowId,
        Integer versionNo,
        String status,
        String startNodeCode,
        List<ActivityView> activities,
        List<TransitionView> transitions
) {

    public record ActivityView(
            String nodeCode,
            String nodeType,
            String name,
            Integer order,
            Long nodeId,
            String config
    ) {
    }

    public record TransitionView(
            String fromNodeCode,
            String toNodeCode,
            String conditionType,
            String conditionExpr,
            Integer priority
    ) {
    }
}
