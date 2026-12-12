package com.approval.system.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record UserView(
        Long id,
        String username,
        String nickname,
        String email,
        String phone,
        Long departmentId,
        String departmentName,
        Integer status,
        boolean mfaEnabled,
        List<RoleBrief> roles,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt
) {
}
