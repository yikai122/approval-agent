package com.approval.system.dto;

import java.time.OffsetDateTime;

public record DepartmentView(
        Long id,
        Long parentId,
        String ancestors,
        Integer level,
        String code,
        String name,
        Long managerId,
        String managerName,
        Integer status,
        String phone,
        String email,
        String description,
        Integer order,
        long userCount,
        OffsetDateTime createdAt
) {
}
