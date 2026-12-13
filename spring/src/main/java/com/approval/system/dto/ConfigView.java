package com.approval.system.dto;

import java.time.OffsetDateTime;

public record ConfigView(
        Long id,
        String configKey,
        String configValue,
        String name,
        Integer status,
        String description,
        OffsetDateTime updatedAt
) {
}
