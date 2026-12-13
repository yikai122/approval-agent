package com.approval.auth;

import com.approval.audit.AuditService;
import com.approval.auth.dto.SessionView;
import com.approval.common.ApiResponse;
import com.approval.common.BusinessException;
import com.approval.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Optional;

/**
 * 在线会话管理：查看本人当前登录的会话、把指定会话踢下线。
 */
@RestController
@RequestMapping("/api/auth/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionMetaRegistry metaRegistry;
    private final SessionRecordService sessionRecordService;
    private final AuditService auditService;

    @GetMapping
    public ApiResponse<List<SessionView>> list(Authentication authentication, HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        String currentSessionId = currentSessionId(request);
        List<SessionView> views = metaRegistry.listByUser(user.getId()).stream()
                .map(meta -> new SessionView(meta.id(), meta.ip(), meta.userAgent(), meta.loginAt(),
                        metaRegistry.lastSeenAt(meta.sessionId()),
                        meta.sessionId().equals(currentSessionId)))
                .toList();
        return ApiResponse.ok(views);
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> kick(@PathVariable String id,
                                  Authentication authentication,
                                  HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        Optional<SessionMeta> target = metaRegistry.findByPublicId(id)
                .filter(meta -> user.getId().equals(meta.userId()));
        if (target.isEmpty()) {
            throw new BusinessException("会话不存在或已失效");
        }
        SessionMeta meta = target.get();
        boolean kicked = metaRegistry.expire(meta.sessionId());
        sessionRecordService.revokeByUuid(meta.id(), user.getId());
        auditService.record("SESSION_KICKED", kicked ? "SUCCESS" : "SKIPPED", user.getId(), user.getUsername(),
                "SESSION", meta.id(), request);
        return ApiResponse.ok();
    }

    private String currentSessionId(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session == null ? "" : session.getId();
    }
}
