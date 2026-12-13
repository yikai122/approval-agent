package com.approval.system.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UserCreateRequest(
        @NotBlank(message = "请输入用户名")
        @Pattern(regexp = "^[a-zA-Z0-9_.-]{3,32}$",
                message = "用户名需为 3-32 位，仅允许字母、数字、下划线、点、中划线")
        String username,

        @NotBlank(message = "请输入初始密码")
        @Size(min = 12, max = 128, message = "密码长度需在 12-128 位之间")
        String password,

        @Size(max = 32, message = "昵称过长")
        String nickname,

        @Email(message = "邮箱格式不正确")
        @Size(max = 128, message = "邮箱过长")
        String email,

        @Pattern(regexp = "^$|^[0-9+\\-]{6,32}$", message = "手机号格式不正确")
        String phone,

        @Size(max = 64, message = "工号过长")
        String employeeNo,

        @Size(max = 512, message = "头像地址过长")
        String avatar,

        @Size(max = 255, message = "备注过长")
        String description,

        Long departmentId,

        Integer status,

        List<Long> roleIds,

        List<Long> postIds
) {
}
