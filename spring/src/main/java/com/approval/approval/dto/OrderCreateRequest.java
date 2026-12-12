package com.approval.approval.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record OrderCreateRequest(
        @NotBlank(message = "请输入标题")
        @Size(max = 200, message = "标题过长")
        String title,

        @NotBlank(message = "请选择单据类型")
        @Pattern(regexp = "PURCHASE|EXPENSE_REIMBURSEMENT", message = "单据类型不合法")
        String orderType,

        @Size(max = 2000, message = "说明过长")
        String reason,

        String invoiceNo,

        @Valid
        List<OrderItemRequest> items
) {
}
