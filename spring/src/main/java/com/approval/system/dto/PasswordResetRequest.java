package com.approval.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordResetRequest(
        @NotBlank(message = "请输入新密码")
        @Size(min = 12, max = 128, message = "密码长度需在 12-128 位之间")
        String password
) {
}
