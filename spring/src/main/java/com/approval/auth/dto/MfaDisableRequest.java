package com.approval.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record MfaDisableRequest(
        @NotBlank(message = "请输入当前密码") String password,
        @NotBlank(message = "请输入动态验证码") String code
) {
}
