package com.approval.auth;

import com.approval.auth.entity.SysUserSession;
import com.approval.auth.mapper.ActiveSessionRow;
import com.approval.auth.mapper.SysUserSessionMapper;
import com.approval.config.SecurityProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;

/**
 * 会话元数据落库：登录写入，登出/踢线/改密吊销。
 *
 * <p>只存 {@code session_id_hash}，不存原始 Cookie 值；对外查询用 {@code uuid}。
 * 当前会话上下文仍由 Servlet 容器与 SessionRegistry 维护，本表用于可查询与追溯。
 */
@Service
@RequiredArgsConstructor
public class SessionRecordService {

    private final SysUserSessionMapper sessionMapper;
    private final SecurityProperties properties;
    /** 最近写 last_access_time 的时间戳，避免每个请求都打库 */
    private final java.util.Map<String, Long> lastTouch = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long TOUCH_INTERVAL_MS = 60_000L;

    public void open(SessionMeta meta) {
        OffsetDateTime loginTime = OffsetDateTime.ofInstant(
                Instant.ofEpochMilli(meta.loginAt()), ZoneId.systemDefault());
        SysUserSession row = new SysUserSession();
        row.setUuid(meta.id());
        row.setSessionIdHash(hash(meta.sessionId()));
        row.setUserId(meta.userId());
        row.setIp(meta.ip());
        row.setUserAgent(meta.userAgent());
        row.setLoginTime(loginTime);
        row.setExpiresTime(loginTime.plus(properties.session().absoluteTimeout()));
        sessionMapper.insert(row);
    }

    public void close(String sessionId, Long actorId) {
        if (sessionId == null) {
            return;
        }
        sessionMapper.revokeByHash(hash(sessionId), actorId, OffsetDateTime.now());
    }

    public void revokeOthers(Long userId, String currentSessionId, Long actorId) {
        if (userId == null || currentSessionId == null) {
            return;
        }
        sessionMapper.revokeOthers(userId, hash(currentSessionId), actorId, OffsetDateTime.now());
    }

    public void revokeByUuid(String uuid, Long actorId) {
        if (uuid == null) {
            return;
        }
        sessionMapper.revokeByUuid(uuid, actorId, OffsetDateTime.now());
    }

    /**
     * 吊销某用户的全部在线会话（删除/停用用户、角色或权限变更时调用）。
     */
    public void revokeAll(Long userId, Long actorId) {
        if (userId == null) {
            return;
        }
        sessionMapper.revokeAllForUser(userId, actorId, OffsetDateTime.now());
    }

    public List<ActiveSessionRow> listActive() {
        return sessionMapper.listActive();
    }

    /**
     * 会话是否已被库内吊销或已过期。
     *
     * <p>过滤器每次请求都查一次，保证多实例/重启后（内存 Registry 不认识该会话）
     * 也能按 {@code sys_user_session.revoked_time} 立即 401。
     */
    public boolean isRevokedOrExpired(String sessionId) {
        if (sessionId == null) {
            return false;
        }
        SysUserSession row = sessionMapper.findBySessionIdHash(hash(sessionId));
        if (row == null) {
            return false;
        }
        if (row.getRevokedTime() != null) {
            return true;
        }
        return row.getExpiresTime() != null && row.getExpiresTime().isBefore(OffsetDateTime.now());
    }

    /**
     * 节流更新会话的最近活跃时间（在线会话页展示用）。
     */
    public void touchLastAccess(String sessionId) {
        if (sessionId == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastTouch.get(sessionId);
        if (last != null && now - last < TOUCH_INTERVAL_MS) {
            return;
        }
        if (lastTouch.size() > 5000) {
            lastTouch.clear();
        }
        lastTouch.put(sessionId, now);
        sessionMapper.touchLastAccess(hash(sessionId), OffsetDateTime.now());
    }

    static String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }
}
