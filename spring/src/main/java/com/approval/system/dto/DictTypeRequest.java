package com.approval.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DictTypeRequest(
        @NotBlank(message = "请输入字典类型编码")
        @Pattern(regexp = "^[a-z][a-z0-9_]{1,63}$",
                message = "字典类型需为小写字母、数字或下划线，且以字母开头")
        String dictType,

        @NotBlank(message = "请输入字典类型名称")
        @Size(max = 100, message = "字典类型名称过长")
        String name,

        Integer status,

        @Size(max = 255, message = "备注过长")
        String description
) {
}
