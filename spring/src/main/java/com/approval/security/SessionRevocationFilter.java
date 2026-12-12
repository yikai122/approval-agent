package com.approval.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 会话吊销：被「在线会话」页面踢下线的会话，下一次请求直接 401。
 *
 * <p>Spring Security 的 ConcurrentSessionFilter 依赖 sessionManagement 的过滤器注册，
 * 而本项目是控制器内手动登录，这里显式按 SessionRegistry 的过期标记做一次拦截，行为更可控。
 */
public class SessionRevocationFilter extends OncePerRequestFilter {

    private final SessionRegistry sessionRegistry;

    public SessionRevocationFilter(SessionRegistry sessionRegistry) {
        this.sessionRegistry = sessionRegistry;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            SessionInformation information = sessionRegistry.getSessionInformation(session.getId());
            if (information != null && information.isExpired()) {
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
        }
        chain.doFilter(request, response);
    }
}
