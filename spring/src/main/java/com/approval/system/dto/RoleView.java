package com.approval.system.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record RoleView(
        Long id,
        String code,
        String name,
        String description,
        long userCount,
        List<Long> permissionIds,
        OffsetDateTime createdAt
) {
}
