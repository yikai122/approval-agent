package com.approval.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话元数据登记表（单实例内存实现）。
 *
 * <p>Spring Security 的 {@link SessionRegistry} 只保存 principal 与最后请求时间，
 * 这里补充 IP、User-Agent、登录时间，供「在线会话」页面展示。
 * 保存的 key 是会话 ID，但对外只返回随机生成的 {@code id}。
 */
@Component
@RequiredArgsConstructor
public class SessionMetaRegistry {

    private final SessionRegistry sessionRegistry;
    private final Map<String, SessionMeta> bySessionId = new ConcurrentHashMap<>();

    public void register(SessionMeta meta) {
        bySessionId.put(meta.sessionId(), meta);
    }

    public void remove(String sessionId) {
        bySessionId.remove(sessionId);
    }

    public Optional<SessionMeta> findByPublicId(String publicId) {
        return bySessionId.values().stream()
                .filter(meta -> meta.id().equals(publicId))
                .findFirst();
    }

    /**
     * 列出该用户仍然有效的会话，顺带清理已经失效的登记项。
     */
    public List<SessionMeta> listByUser(Long userId) {
        List<SessionMeta> result = bySessionId.values().stream()
                .filter(meta -> userId.equals(meta.userId()))
                .filter(this::isAlive)
                .sorted(Comparator.comparingLong(SessionMeta::loginAt).reversed())
                .toList();
        bySessionId.values().removeIf(meta -> userId.equals(meta.userId()) && !isAlive(meta));
        return result;
    }

    public long lastSeenAt(String sessionId) {
        SessionInformation information = sessionRegistry.getSessionInformation(sessionId);
        return information == null || information.getLastRequest() == null
                ? 0L
                : information.getLastRequest().getTime();
    }

    public boolean expire(String sessionId) {
        SessionInformation information = sessionRegistry.getSessionInformation(sessionId);
        remove(sessionId);
        if (information == null || information.isExpired()) {
            return false;
        }
        information.expireNow();
        return true;
    }

    private boolean isAlive(SessionMeta meta) {
        SessionInformation information = sessionRegistry.getSessionInformation(meta.sessionId());
        return information != null && !information.isExpired();
    }
}
