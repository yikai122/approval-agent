package com.approval.system.dto;

import java.time.OffsetDateTime;

public record DepartmentView(
        Long id,
        String code,
        String name,
        Long managerId,
        String managerName,
        String remark,
        Integer sortNo,
        long userCount,
        OffsetDateTime createdAt
) {
}
