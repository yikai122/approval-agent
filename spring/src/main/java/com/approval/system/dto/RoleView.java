package com.approval.system.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record RoleView(
        Long id,
        String code,
        String name,
        Integer status,
        Integer sort,
        boolean builtIn,
        String dataScope,
        String description,
        long userCount,
        List<Long> deptIds,
        List<Long> permissionIds,
        OffsetDateTime createdAt
) {
}
