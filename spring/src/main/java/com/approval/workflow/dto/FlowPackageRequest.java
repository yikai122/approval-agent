package com.approval.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新建流程模板的请求。
 */
public record FlowPackageRequest(
        @NotBlank(message = "请输入流程编码")
        @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,63}$",
                message = "流程编码需为大写字母、数字或下划线，且以字母开头")
        String code,

        @NotBlank(message = "请输入流程名称")
        @Size(max = 128, message = "流程名称过长")
        String name,

        @NotBlank(message = "请选择单据类型")
        @Pattern(regexp = "^(PURCHASE|EXPENSE_REIMBURSEMENT)$",
                message = "单据类型只能是 PURCHASE 或 EXPENSE_REIMBURSEMENT")
        String orderType,

        @Size(max = 255, message = "说明过长")
        String description
) {
}
