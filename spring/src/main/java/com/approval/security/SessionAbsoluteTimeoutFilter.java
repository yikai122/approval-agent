package com.approval.security;

import com.approval.config.SecurityProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 会话绝对时长上限：空闲超时由容器管，这里限制登录后的最长寿命。
 */
public class SessionAbsoluteTimeoutFilter extends OncePerRequestFilter {

    private final long timeoutMillis;

    public SessionAbsoluteTimeoutFilter(SecurityProperties properties) {
        this.timeoutMillis = properties.session().absoluteTimeout().toMillis();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            Object loginAt = session.getAttribute(SessionKeys.LOGIN_AT);
            if (loginAt instanceof Long issuedAt && System.currentTimeMillis() - issuedAt > timeoutMillis) {
                session.invalidate();
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.getWriter().write("{\"code\":401,\"message\":\"会话已过期，请重新登录\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
