package com.approval.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordResetRequest(
        @NotBlank(message = "请输入新密码")
        @Size(min = 12, max = 128, message = "密码长度至少 12 位")
        String password
) {
}
