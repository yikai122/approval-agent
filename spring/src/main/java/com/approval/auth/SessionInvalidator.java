package com.approval.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 会话吊销：用户被删除/停用，或角色/权限变更后，让受影响会话下一次请求即 401。
 *
 * <p>两处状态都要处理：
 * <ul>
 *   <li>内存 {@link SessionRegistry}：标记 expired，{@code SessionRevocationFilter} 下一次请求直接 401；</li>
 *   <li>库内 {@code sys_user_session}：写 revoked_time，供审计与在线会话页追溯。</li>
 * </ul>
 * 内存标记不是事务性的，但方向是"多踢"而不是"漏踢"，失败时仍按 fail-closed 处理。
 */
@Service
@RequiredArgsConstructor
public class SessionInvalidator {

    private final SessionRegistry sessionRegistry;
    private final SessionMetaRegistry sessionMetaRegistry;
    private final SessionRecordService sessionRecordService;

    /**
     * 吊销某个用户的全部在线会话。
     */
    public void revokeAllSessions(Long userId) {
        if (userId == null) {
            return;
        }
        sessionRecordService.revokeAll(userId, currentActorId());
        List<SessionMeta> sessions = sessionMetaRegistry.listByUser(userId);
        for (SessionMeta session : sessions) {
            SessionInformation information = sessionRegistry.getSessionInformation(session.sessionId());
            if (information != null && !information.isExpired()) {
                information.expireNow();
            }
            sessionMetaRegistry.remove(session.sessionId());
        }
    }

    private Long currentActorId() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof com.approval.security.LoginUser actor) {
            return actor.getId();
        }
        return null;
    }
}
