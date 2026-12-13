package com.approval.approval.controller;

import com.approval.approval.dto.OrderActionRequest;
import com.approval.approval.dto.OrderCreateRequest;
import com.approval.approval.dto.OrderHeaderView;
import com.approval.approval.service.OrderApprovalService;
import com.approval.audit.Audit;
import com.approval.common.ApiResponse;
import com.approval.common.PageResult;
import com.approval.security.LoginUser;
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

    @PostMapping
    @PreAuthorize("hasAuthority('approval:order:create')")
    @Audit(eventType = "ORDER_CREATED", module = "单据中心", action = "新建单据",
            targetType = "ORDER", targetId = "#result")
    public ApiResponse<Long> create(@Valid @RequestBody OrderCreateRequest body,
                                    Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.create(user, body));
    }

    @PostMapping("/draft")
    @PreAuthorize("hasAuthority('approval:order:create')")
    @Audit(eventType = "ORDER_DRAFT_SAVED", module = "单据中心", action = "保存草稿",
            targetType = "ORDER", targetId = "#result")
    public ApiResponse<Long> saveDraft(@Valid @RequestBody OrderCreateRequest body,
                                       Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.createDraft(user, body));
    }

    @PutMapping("/{id}/draft")
    @PreAuthorize("hasAuthority('approval:order:create')")
    @Audit(eventType = "ORDER_DRAFT_UPDATED", module = "单据中心", action = "更新草稿",
            targetType = "ORDER", targetId = "#id")
    public ApiResponse<Void> updateDraft(@PathVariable Long id,
                                         @Valid @RequestBody OrderCreateRequest body,
                                         Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.updateDraft(id, user, body);
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('approval:order:create')")
    @Audit(eventType = "ORDER_SUBMITTED", module = "单据中心", action = "提交单据",
            targetType = "ORDER", targetId = "#id")
    public ApiResponse<Void> submit(@PathVariable Long id, Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.submit(id, user);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('approval:order:create')")
    @Audit(eventType = "ORDER_DELETED", module = "单据中心", action = "删除单据",
            targetType = "ORDER", targetId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id, Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.deleteDraft(id, user);
        return ApiResponse.ok();
    }

    @GetMapping("/done")
    @PreAuthorize("hasAuthority('approval:order:view')")
    public ApiResponse<PageResult<OrderHeaderView>> done(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.pageDone(user.getId(), Math.max(page, 1),
                Math.min(Math.max(size, 1), 100)));
    }

    @GetMapping("/initiated")
    @PreAuthorize("hasAuthority('approval:order:view')")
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
    @PreAuthorize("hasAuthority('approval:order:view')")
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
    @PreAuthorize("hasAuthority('approval:order:view')")
    public ApiResponse<PageResult<OrderHeaderView>> todo(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.pageTodo(user.getId(), Math.max(page, 1),
                Math.min(Math.max(size, 1), 100)));
    }

    @GetMapping("/all")
    @PreAuthorize("hasAuthority('approval:order:view')")
    public ApiResponse<PageResult<OrderHeaderView>> all(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String orderType,
            Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.pageAll(user, Math.max(page, 1),
                Math.min(Math.max(size, 1), 100), status, orderType));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('approval:order:view')")
    public ApiResponse<OrderHeaderView> get(@PathVariable Long id, Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        return ApiResponse.ok(orderService.get(id, user));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('approval:order:approve')")
    @Audit(eventType = "ORDER_APPROVED", module = "审批中心", action = "审批通过",
            targetType = "ORDER", targetId = "#id")
    public ApiResponse<Void> approve(@PathVariable Long id,
                                     @Valid @RequestBody(required = false) OrderActionRequest body,
                                     Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.approve(id, user, body == null ? null : body.comment());
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('approval:order:approve')")
    @Audit(eventType = "ORDER_REJECTED", module = "审批中心", action = "审批驳回",
            targetType = "ORDER", targetId = "#id")
    public ApiResponse<Void> reject(@PathVariable Long id,
                                    @Valid @RequestBody OrderActionRequest body,
                                    Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.reject(id, user, body.comment());
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("hasAuthority('approval:order:view')")
    @Audit(eventType = "ORDER_WITHDRAWN", module = "单据中心", action = "撤回单据",
            targetType = "ORDER", targetId = "#id")
    public ApiResponse<Void> withdraw(@PathVariable Long id, Authentication authentication) {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        orderService.withdraw(id, user);
        return ApiResponse.ok();
    }
}
