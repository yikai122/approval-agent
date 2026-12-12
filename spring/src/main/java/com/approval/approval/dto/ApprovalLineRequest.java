package com.approval.approval.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ApprovalLineRequest(
        @NotBlank(message = "请输入项目名称")
        @Size(max = 255, message = "项目名称过长")
        String itemName,

        @Size(max = 500, message = "说明过长")
        String description,

        @NotNull(message = "请输入数量")
        @DecimalMin(value = "0.0001", message = "数量必须大于 0")
        BigDecimal quantity,

        @NotNull(message = "请输入单价")
        @DecimalMin(value = "0", message = "单价不能为负数")
        BigDecimal unitPrice
) {
}
