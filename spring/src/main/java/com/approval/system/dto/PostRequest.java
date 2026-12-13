package com.approval.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PostRequest(
        @NotBlank(message = "请输入岗位编码")
        @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,63}$",
                message = "岗位编码需为大写字母、数字或下划线，且以字母开头")
        String code,

        @NotBlank(message = "请输入岗位名称")
        @Size(max = 64, message = "岗位名称过长")
        String name,

        Integer sort,

        Integer status,

        @Size(max = 255, message = "备注过长")
        String description
) {
}
