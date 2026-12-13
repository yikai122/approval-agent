package com.approval.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record RoleRequest(
        @NotBlank(message = "请输入角色标识")
        @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,63}$", message = "角色标识需为大写字母、数字或下划线，且以字母开头")
        String code,

        @NotBlank(message = "请输入角色名称")
        @Size(max = 64, message = "角色名称过长")
        String name,

        @Size(max = 255, message = "备注过长")
        String description,

        Integer status,

        Integer sort,

        String dataScope,

        List<Long> deptIds,

        List<Long> permissionIds
) {
}
