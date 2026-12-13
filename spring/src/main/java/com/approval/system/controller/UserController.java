package com.approval.system.controller;

import com.approval.audit.Audit;
import com.approval.common.ApiResponse;
import com.approval.common.PageResult;
import com.approval.security.LoginUser;
import com.approval.system.dto.PasswordResetRequest;
import com.approval.system.dto.UserCreateRequest;
import com.approval.system.dto.UserUpdateRequest;
import com.approval.system.dto.UserView;
import com.approval.system.service.UserService;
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
@RequestMapping("/api/system/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping
    @PreAuthorize("hasAuthority('system:user:list')")
    public ApiResponse<PageResult<UserView>> page(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String keyword) {
        long safeSize = Math.min(Math.max(size, 1), 100);
        long safePage = Math.max(page, 1);
        return ApiResponse.ok(userService.page(safePage, safeSize, keyword));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('system:user:list')")
    public ApiResponse<UserView> get(@PathVariable Long id) {
        return ApiResponse.ok(userService.get(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:user:create')")
    @Audit(eventType = "USER_CREATED", module = "用户管理", action = "新增用户",
            targetType = "USER", targetId = "#result")
    public ApiResponse<Long> create(@Valid @RequestBody UserCreateRequest request) {
        return ApiResponse.ok(userService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('system:user:update')")
    @Audit(eventType = "USER_UPDATED", module = "用户管理", action = "修改用户",
            targetType = "USER", targetId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody UserUpdateRequest request,
                                    Authentication authentication) {
        Long actorId = authentication.getPrincipal() instanceof LoginUser user ? user.getId() : null;
        userService.update(id, request, actorId);
        return ApiResponse.ok();
    }

    @PutMapping("/{id}/password")
    @PreAuthorize("hasAuthority('system:user:reset-password')")
    @Audit(eventType = "USER_PASSWORD_RESET", module = "用户管理", action = "重置密码",
            targetType = "USER", targetId = "#id")
    public ApiResponse<Void> resetPassword(@PathVariable Long id,
                                           @Valid @RequestBody PasswordResetRequest request) {
        userService.resetPassword(id, request.password());
        return ApiResponse.ok();
    }

    @PutMapping("/{id}/unlock")
    @PreAuthorize("hasAuthority('system:user:unlock')")
    @Audit(eventType = "USER_UNLOCKED", module = "用户管理", action = "解除登录锁定",
            targetType = "USER", targetId = "#id")
    public ApiResponse<Void> unlock(@PathVariable Long id) {
        userService.unlock(id);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:user:delete')")
    @Audit(eventType = "USER_DELETED", module = "用户管理", action = "删除用户",
            targetType = "USER", targetId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id, Authentication authentication) {
        Long actorId = authentication.getPrincipal() instanceof LoginUser user ? user.getId() : null;
        userService.delete(id, actorId);
        return ApiResponse.ok();
    }
}
