package com.approval.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DictDataRequest(
        @NotNull(message = "请选择字典类型")
        Long typeId,

        @NotBlank(message = "请输入字典标签")
        @Size(max = 100, message = "字典标签过长")
        String label,

        @NotBlank(message = "请输入字典值")
        @Size(max = 100, message = "字典值过长")
        String value,

        Integer sort,

        Integer status,

        @Size(max = 255, message = "备注过长")
        String description
) {
}
