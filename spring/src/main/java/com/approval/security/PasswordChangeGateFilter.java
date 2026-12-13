package com.approval.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * 强制改密闸门：管理员重置密码后，会话只能访问改密、登出与身份查询接口。
 *
 * <p>与 SessionRevocationFilter 分开：后者处理“会话被踢”，本过滤器处理“人还在、但必须先改密”。
 */
public class PasswordChangeGateFilter extends OncePerRequestFilter {

    private static final Set<String> ALLOWED_PATHS = Set.of(
            "/api/auth/password",
            "/api/auth/logout",
            "/api/auth/me",
            "/api/auth/csrf",
            "/api/auth/captcha",
            "/api/auth/sessions",
            "/actuator/health");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && Boolean.TRUE.equals(session.getAttribute(SessionKeys.PASSWORD_CHANGE_REQUIRED))
                && !ALLOWED_PATHS.contains(request.getRequestURI())) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"code\":403,\"message\":\"请先修改密码\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
