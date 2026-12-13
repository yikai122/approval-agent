package com.approval.system.dto;

import java.time.OffsetDateTime;

public record DictTypeView(
        Long id,
        String dictType,
        String name,
        Integer status,
        String description,
        OffsetDateTime createdAt
) {
}
