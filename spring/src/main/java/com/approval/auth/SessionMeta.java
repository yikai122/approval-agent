package com.approval.auth;

/**
 * 会话元数据。对外只暴露 {@code id}，它与会话 Cookie 值无关，避免把会话标识交给前端。
 */
public record SessionMeta(
        String id,
        String sessionId,
        Long userId,
        String username,
        String ip,
        String userAgent,
        long loginAt
) {
}
