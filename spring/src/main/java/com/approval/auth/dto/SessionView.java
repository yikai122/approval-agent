package com.approval.auth.dto;

/**
 * @param id         会话对外标识（随机串，不是会话 Cookie 的值）
 * @param ip         登录来源 IP
 * @param userAgent  客户端 User-Agent
 * @param loginAt    登录时间（毫秒时间戳）
 * @param lastSeenAt 最近一次请求时间（毫秒时间戳）
 * @param current    是否为当前正在使用的会话
 */
public record SessionView(
        String id,
        String ip,
        String userAgent,
        long loginAt,
        long lastSeenAt,
        boolean current
) {
}
