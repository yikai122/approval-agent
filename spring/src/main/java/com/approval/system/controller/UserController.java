package com.approval.system.controller;

import com.approval.audit.AuditService;
import com.approval.common.ApiResponse;
import com.approval.common.PageResult;
import com.approval.security.LoginUser;
import com.approval.system.dto.PasswordResetRequest;
import com.approval.system.dto.UserCreateRequest;
import com.approval.system.dto.UserUpdateRequest;
import com.approval.system.dto.UserView;
import com.approval.system.service.UserService;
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
@RequestMapping("/api/system/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final AuditService auditService;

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
    public ApiResponse<Long> create(@Valid @RequestBody UserCreateRequest request,
                                    Authentication authentication,
                                    HttpServletRequest httpRequest) {
        Long id = userService.create(request);
        auditService.record("USER_CREATED", "SUCCESS", actorId(authentication), actorName(authentication),
                "USER", String.valueOf(id), httpRequest);
        return ApiResponse.ok(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('system:user:update')")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody UserUpdateRequest request,
                                    Authentication authentication,
                                    HttpServletRequest httpRequest) {
        userService.update(id, request);
        auditService.record("USER_UPDATED", "SUCCESS", actorId(authentication), actorName(authentication),
                "USER", String.valueOf(id), httpRequest);
        return ApiResponse.ok();
    }

    @PutMapping("/{id}/password")
    @PreAuthorize("hasAuthority('system:user:update')")
    public ApiResponse<Void> resetPassword(@PathVariable Long id,
                                           @Valid @RequestBody PasswordResetRequest request,
                                           Authentication authentication,
                                           HttpServletRequest httpRequest) {
        userService.resetPassword(id, request.password());
        auditService.record("USER_PASSWORD_RESET", "SUCCESS", actorId(authentication),
                actorName(authentication), "USER", String.valueOf(id), httpRequest);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:user:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id,
                                    Authentication authentication,
                                    HttpServletRequest httpRequest) {
        userService.delete(id, actorId(authentication));
        auditService.record("USER_DELETED", "SUCCESS", actorId(authentication), actorName(authentication),
                "USER", String.valueOf(id), httpRequest);
        return ApiResponse.ok();
    }

    private Long actorId(Authentication authentication) {
        return authentication.getPrincipal() instanceof LoginUser user ? user.getId() : null;
    }

    private String actorName(Authentication authentication) {
        if (authentication.getPrincipal() instanceof LoginUser user) {
            return user.getUsername();
        }
        return authentication.getName();
    }
}
