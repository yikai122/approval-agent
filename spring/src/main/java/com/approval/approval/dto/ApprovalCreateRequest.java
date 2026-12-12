package com.approval.approval.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record ApprovalCreateRequest(
        @NotBlank(message = "请输入标题")
        @Size(max = 200, message = "标题过长")
        String title,

        @Size(max = 32, message = "类型过长")
        String category,

        @Size(max = 2000, message = "说明过长")
        String content,

        @DecimalMin(value = "0", message = "金额不能为负数")
        BigDecimal amount,

        String invoiceNo,

        @Valid
        List<ApprovalLineRequest> lines
) {
}
