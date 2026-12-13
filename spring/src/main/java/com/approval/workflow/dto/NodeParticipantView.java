package com.approval.workflow.dto;

/**
 * 节点办理人配置的展示视图。
 */
public record NodeParticipantView(
        Long id,
        String ruleType,
        Long sourceId,
        String sourceName,
        String deptScope,
        Boolean allowSelfApproval,
        Integer priority,
        Integer status
) {
}
