package com.approval.security;

import com.approval.auth.SessionRecordService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 会话吊销：被「在线会话」页面踢下线的会话，下一次请求直接 401。
 *
 * <p>两路判定缺一不可：
 * <ol>
 *   <li>内存 {@link SessionRegistry} 的 expired 标记（同实例踢线即时生效）；</li>
 *   <li>库内 {@code sys_user_session.revoked_time / expires_time}（多实例、重启后仍生效）。</li>
 * </ol>
 */
@Component
@RequiredArgsConstructor
public class SessionRevocationFilter extends OncePerRequestFilter {

    private final SessionRegistry sessionRegistry;
    private final SessionRecordService sessionRecordService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            SessionInformation information = sessionRegistry.getSessionInformation(session.getId());
            boolean registryExpired = information != null && information.isExpired();
            boolean revoked = registryExpired || sessionRecordService.isRevokedOrExpired(session.getId());
            if (revoked) {
                sessionRegistry.removeSessionInformation(session.getId());
                SecurityContextHolder.clearContext();
                try {
                    session.invalidate();
                } catch (IllegalStateException ignored) {
                    // 会话可能已被并发请求销毁，忽略
                }
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.getWriter().write("{\"code\":401,\"message\":\"会话已失效，请重新登录\"}");
                return;
            }
            sessionRecordService.touchLastAccess(session.getId());
        }
        chain.doFilter(request, response);
    }
}
