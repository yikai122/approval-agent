package com.approval.workflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 保存流程版本草稿的请求：整版覆盖，节点与流转以编码互相引用。
 */
public record WorkflowVersionSaveRequest(
        @NotBlank(message = "请指定开始节点")
        String startNodeCode,

        @NotEmpty(message = "流程至少需要一个节点")
        @Valid
        List<ActivityRequest> activities,

        @Valid
        List<TransitionRequest> transitions
) {

    public record ActivityRequest(
            @NotBlank(message = "请输入节点编码")
            @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,63}$",
                    message = "节点编码需为大写字母、数字或下划线，且以字母开头")
            String nodeCode,

            @NotBlank(message = "请选择节点类型")
            @Pattern(regexp = "^(SUBMIT|END|NODE)$", message = "节点类型只能是 SUBMIT、END 或 NODE")
            String nodeType,

            @NotBlank(message = "请输入节点名称")
            @Size(max = 128, message = "节点名称过长")
            String name,

            Integer order,

            Long nodeId,

            String config
    ) {
    }

    public record TransitionRequest(
            @NotBlank(message = "请选择来源节点")
            String fromNodeCode,

            @NotBlank(message = "请选择目标节点")
            String toNodeCode,

            @NotBlank(message = "请选择条件类型")
            String conditionType,

            String conditionExpr,

            Integer priority
    ) {
    }
}
