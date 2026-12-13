package com.approval.system.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record UserView(
        Long id,
        String username,
        String nickname,
        String employeeNo,
        String email,
        String phone,
        Long departmentId,
        String departmentName,
        String avatar,
        String description,
        Integer status,
        boolean mustChangePassword,
        List<RoleBrief> roles,
        List<Long> postIds,
        List<String> postNames,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt
) {
}
