package com.approval.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 节点办理人配置的写入请求。
 */
public record NodeParticipantRequest(
        @NotBlank(message = "请选择规则类型")
        @Pattern(regexp = "^(USER|DEPT|ROLE)$", message = "规则类型只能是 USER、DEPT 或 ROLE")
        String ruleType,

        Long sourceId,

        @Pattern(regexp = "^$|^(MANAGER|ALL)$", message = "部门范围只能是 MANAGER 或 ALL")
        String deptScope,

        Boolean allowSelfApproval,

        Integer priority
) {
}
