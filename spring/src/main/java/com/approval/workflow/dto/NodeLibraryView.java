package com.approval.workflow.dto;

import java.util.List;

/**
 * 节点库节点的展示视图。
 */
public record NodeLibraryView(
        Long id,
        String code,
        String name,
        String executorType,
        String description,
        String config,
        Integer status,
        List<NodeParticipantView> participants
) {
}
