package com.approval.auth.dto;

import java.time.OffsetDateTime;

public record AdminSessionView(
        String id,
        Long userId,
        String username,
        String ip,
        String userAgent,
        OffsetDateTime loginTime,
        OffsetDateTime lastAccessTime,
        OffsetDateTime expiresTime
) {
}
