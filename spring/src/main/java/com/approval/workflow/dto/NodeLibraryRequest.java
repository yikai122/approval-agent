package com.approval.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 节点库节点的写入请求。
 */
public record NodeLibraryRequest(
        @NotBlank(message = "请输入节点编码")
        @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,63}$",
                message = "节点编码需为大写字母、数字或下划线，且以字母开头")
        String code,

        @NotBlank(message = "请输入节点名称")
        @Size(max = 128, message = "节点名称过长")
        String name,

        @NotBlank(message = "请选择执行者类型")
        @Pattern(regexp = "^(MANUAL|AGENT)$", message = "执行者类型只能是 MANUAL 或 AGENT")
        String executorType,

        @Size(max = 255, message = "说明过长")
        String description,

        String config,

        Integer status,

        List<NodeParticipantRequest> participants
) {
}
