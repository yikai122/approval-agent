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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
