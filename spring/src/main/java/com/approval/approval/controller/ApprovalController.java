package com.approval.approval.controller;

import com.approval.approval.dto.ApprovalActionRequest;
import com.approval.approval.dto.ApprovalCreateRequest;
import com.approval.approval.dto.ApprovalView;
import com.approval.approval.service.ApprovalService;
import com.approval.audit.AuditService;
import com.approval.common.ApiResponse;
import com.approval.common.PageResult;
import com.approval.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/approvals")
@RequiredArgsConstructor
public class ApprovalController {

    private final ApprovalService approvalService;
    private final AuditService auditService;

    @PostMapping
    @PreAuthorize("hasAuthority('approval:create')")
    public ApiResponse<Long> create(@Valid @RequestBody ApprovalCreateRequest body,
                                    Authentication authentication,
                                    HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        Long id = approvalService.create(user, body);
        auditService.record("APPROVAL_CREATED", "SUCCESS", user.getId(), user.getUsername(),
                "APPROVAL", String.valueOf(id), request);
        return ApiResponse.ok(id);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('approval:view')")
    public ApiResponse<PageResult<ApprovalView>> mine(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String status,
            Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(approvalService.pageMine(user.getId(), Math.max(page, 1),
                Math.min(Math.max(size, 1), 100), status));
    }

    @GetMapping("/todo")
    @PreAuthorize("hasAuthority('approval:view')")
    public ApiResponse<PageResult<ApprovalView>> todo(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(approvalService.pageTodo(user.getId(), Math.max(page, 1),
                Math.min(Math.max(size, 1), 100)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('approval:view')")
    public ApiResponse<ApprovalView> get(@PathVariable Long id, Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(approvalService.get(id, user));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('approval:approve')")
    public ApiResponse<Void> approve(@PathVariable Long id,
                                     @Valid @RequestBody(required = false) ApprovalActionRequest body,
                                     Authentication authentication,
                                     HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        approvalService.approve(id, user, body == null ? null : body.comment());
        auditService.record("APPROVAL_APPROVED", "SUCCESS", user.getId(), user.getUsername(),
                "APPROVAL", String.valueOf(id), request);
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('approval:approve')")
    public ApiResponse<Void> reject(@PathVariable Long id,
                                    @Valid @RequestBody ApprovalActionRequest body,
                                    Authentication authentication,
                                    HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        approvalService.reject(id, user, body.comment());
        auditService.record("APPROVAL_REJECTED", "SUCCESS", user.getId(), user.getUsername(),
                "APPROVAL", String.valueOf(id), request);
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("hasAuthority('approval:view')")
    public ApiResponse<Void> withdraw(@PathVariable Long id,
                                      Authentication authentication,
                                      HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        approvalService.withdraw(id, user);
        auditService.record("APPROVAL_WITHDRAWN", "SUCCESS", user.getId(), user.getUsername(),
                "APPROVAL", String.valueOf(id), request);
        return ApiResponse.ok();
    }
}
