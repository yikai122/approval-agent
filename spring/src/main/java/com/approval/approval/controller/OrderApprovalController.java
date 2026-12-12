package com.approval.approval.controller;

import com.approval.approval.dto.OrderActionRequest;
import com.approval.approval.dto.OrderCreateRequest;
import com.approval.approval.dto.OrderHeaderView;
import com.approval.approval.service.OrderApprovalService;
import com.approval.audit.AuditService;
import com.approval.common.ApiResponse;
import com.approval.common.PageResult;
import com.approval.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderApprovalController {

    private final OrderApprovalService orderService;
    private final AuditService auditService;

    @PostMapping
    @PreAuthorize("hasAuthority('order:create')")
    public ApiResponse<Long> create(@Valid @RequestBody OrderCreateRequest body,
                                    Authentication authentication,
                                    HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        Long id = orderService.create(user, body);
        auditService.record("ORDER_CREATED", "SUCCESS", user.getId(), user.getUsername(),
                "ORDER", String.valueOf(id), request);
        return ApiResponse.ok(id);
    }

    @PostMapping("/draft")
    @PreAuthorize("hasAuthority('order:create')")
    public ApiResponse<Long> saveDraft(@Valid @RequestBody OrderCreateRequest body,
                                       Authentication authentication,
                                       HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        Long id = orderService.createDraft(user, body);
        auditService.record("ORDER_DRAFT_SAVED", "SUCCESS", user.getId(), user.getUsername(),
                "ORDER", String.valueOf(id), request);
        return ApiResponse.ok(id);
    }

    @PutMapping("/{id}/draft")
    @PreAuthorize("hasAuthority('order:create')")
    public ApiResponse<Void> updateDraft(@PathVariable Long id,
                                         @Valid @RequestBody OrderCreateRequest body,
                                         Authentication authentication,
                                         HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.updateDraft(id, user, body);
        auditService.record("ORDER_DRAFT_UPDATED", "SUCCESS", user.getId(), user.getUsername(),
                "ORDER", String.valueOf(id), request);
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('order:create')")
    public ApiResponse<Void> submit(@PathVariable Long id,
                                    Authentication authentication,
                                    HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.submit(id, user);
        auditService.record("ORDER_SUBMITTED", "SUCCESS", user.getId(), user.getUsername(),
                "ORDER", String.valueOf(id), request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('order:create')")
    public ApiResponse<Void> delete(@PathVariable Long id,
                                    Authentication authentication,
                                    HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.deleteDraft(id, user);
        auditService.record("ORDER_DELETED", "SUCCESS", user.getId(), user.getUsername(),
                "ORDER", String.valueOf(id), request);
        return ApiResponse.ok();
    }

    @GetMapping("/done")
    @PreAuthorize("hasAuthority('order:view')")
    public ApiResponse<PageResult<OrderHeaderView>> done(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.pageDone(user.getId(), Math.max(page, 1),
                Math.min(Math.max(size, 1), 100)));
    }

    @GetMapping("/initiated")
    @PreAuthorize("hasAuthority('order:view')")
    public ApiResponse<PageResult<OrderHeaderView>> initiated(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String orderType,
            Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.pageMine(user.getId(), Math.max(page, 1),
                Math.min(Math.max(size, 1), 100), status, orderType));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('order:view')")
    public ApiResponse<PageResult<OrderHeaderView>> mine(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String orderType,
            Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.pageMine(user.getId(), Math.max(page, 1),
                Math.min(Math.max(size, 1), 100), status, orderType));
    }

    @GetMapping("/todo")
    @PreAuthorize("hasAuthority('order:view')")
    public ApiResponse<PageResult<OrderHeaderView>> todo(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.pageTodo(user.getId(), Math.max(page, 1),
                Math.min(Math.max(size, 1), 100)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('order:view')")
    public ApiResponse<OrderHeaderView> get(@PathVariable Long id, Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.get(id, user));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('order:approve')")
    public ApiResponse<Void> approve(@PathVariable Long id,
                                     @Valid @RequestBody(required = false) OrderActionRequest body,
                                     Authentication authentication,
                                     HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.approve(id, user, body == null ? null : body.comment());
        auditService.record("ORDER_APPROVED", "SUCCESS", user.getId(), user.getUsername(),
                "ORDER", String.valueOf(id), request);
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('order:approve')")
    public ApiResponse<Void> reject(@PathVariable Long id,
                                    @Valid @RequestBody OrderActionRequest body,
                                    Authentication authentication,
                                    HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.reject(id, user, body.comment());
        auditService.record("ORDER_REJECTED", "SUCCESS", user.getId(), user.getUsername(),
                "ORDER", String.valueOf(id), request);
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("hasAuthority('order:view')")
    public ApiResponse<Void> withdraw(@PathVariable Long id,
                                      Authentication authentication,
                                      HttpServletRequest request) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.withdraw(id, user);
        auditService.record("ORDER_WITHDRAWN", "SUCCESS", user.getId(), user.getUsername(),
                "ORDER", String.valueOf(id), request);
        return ApiResponse.ok();
    }
}
