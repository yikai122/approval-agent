package com.approval.auth.controller;

import com.approval.audit.AuditService;
import com.approval.auth.SessionMetaRegistry;
import com.approval.auth.SessionRecordService;
import com.approval.auth.dto.AdminSessionView;
import com.approval.common.ApiResponse;
import com.approval.common.BusinessException;
import com.approval.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理员视角的在线会话：列表来自 sys_user_session，踢线同时吊销库内记录。
 */
@RestController
@RequestMapping("/api/system/sessions")
@RequiredArgsConstructor
public class AdminSessionController {

    private final SessionRecordService sessionRecordService;
    private final SessionMetaRegistry sessionMetaRegistry;
    private final AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('system:session:list')")
    public ApiResponse<List<AdminSessionView>> list() {
        List<AdminSessionView> views = sessionRecordService.listActive().stream()
                .map(row -> new AdminSessionView(row.getUuid(), row.getUserId(), row.getUsername(),
                        row.getIp(), row.getUserAgent(), row.getLoginTime(),
                        row.getLastAccessTime(), row.getExpiresTime()))
                .toList();
        return ApiResponse.ok(views);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:session:kick')")
    public ApiResponse<Void> kick(@PathVariable String id,
                                  Authentication authentication,
                                  HttpServletRequest request) {
        LoginUser actor = (LoginUser) authentication.getPrincipal();
        boolean expired = sessionMetaRegistry.findByPublicId(id)
                .map(meta -> sessionMetaRegistry.expire(meta.sessionId()))
                .orElse(false);
        sessionRecordService.revokeByUuid(id, actor.getId());
        auditService.record("SESSION_KICKED", expired ? "SUCCESS" : "SKIPPED",
                actor.getId(), actor.getUsername(), "SESSION", id, request);
        if (!expired) {
            throw new BusinessException("会话不存在或已失效，已清理库内记录");
        }
        return ApiResponse.ok();
    }
}
