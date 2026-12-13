package com.approval.system.dto;

import java.time.OffsetDateTime;

public record PostView(
        Long id,
        String code,
        String name,
        Integer sort,
        Integer status,
        String description,
        OffsetDateTime createdAt
) {
}
