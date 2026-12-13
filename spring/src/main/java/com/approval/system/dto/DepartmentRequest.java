package com.approval.system.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DepartmentRequest(
        @NotBlank(message = "请输入部门编码")
        @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,63}$",
                message = "部门编码需为大写字母、数字或下划线，且以字母开头")
        String code,

        @NotBlank(message = "请输入部门名称")
        @Size(max = 64, message = "部门名称过长")
        String name,

        Long managerId,

        Long parentId,

        Integer status,

        @Pattern(regexp = "^$|^[0-9+\\-]{6,32}$", message = "部门电话格式不正确")
        String phone,

        @Email(message = "部门邮箱格式不正确")
        @Size(max = 128, message = "部门邮箱过长")
        String email,

        @Size(max = 255, message = "备注过长")
        String description,

        Integer order
) {
}
