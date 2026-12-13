package com.approval.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ConfigRequest(
        @NotBlank(message = "请输入参数键")
        @Pattern(regexp = "^[a-zA-Z][a-zA-Z0-9_.-]{1,127}$",
                message = "参数键需为字母开头，可含字母、数字、下划线、点和中划线")
        String configKey,

        @Size(max = 4000, message = "参数值过长")
        String configValue,

        @NotBlank(message = "请输入参数名称")
        @Size(max = 128, message = "参数名称过长")
        String name,

        Integer status,

        @Size(max = 255, message = "备注过长")
        String description
) {
}
