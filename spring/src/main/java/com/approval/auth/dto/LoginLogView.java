package com.approval.auth.dto;

import java.time.OffsetDateTime;

public record LoginLogView(
        Long id,
        String username,
        Long userId,
        String ip,
        String userAgent,
        String result,
        String message,
        OffsetDateTime loginTime
) {
}
