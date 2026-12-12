package com.approval.system.controller;

import com.approval.audit.AuditService;
import com.approval.common.ApiResponse;
import com.approval.common.PageResult;
import com.approval.security.LoginUser;
import com.approval.system.dto.RoleRequest;
import com.approval.system.dto.RoleView;
import com.approval.system.entity.SysPermission;
import com.approval.system.service.RoleService;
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

import java.util.List;

@RestController
@RequestMapping("/api/system")
@RequiredArgsConstructor
public class RoleController {

    private final RoleService roleService;
    private final AuditService auditService;

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('system:role:list')")
    public ApiResponse<PageResult<RoleView>> page(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String keyword) {
        long safeSize = Math.min(Math.max(size, 1), 100);
        long safePage = Math.max(page, 1);
        return ApiResponse.ok(roleService.page(safePage, safeSize, keyword));
    }

    @GetMapping("/roles/options")
    @PreAuthorize("hasAnyAuthority('system:role:list', 'system:user:list')")
    public ApiResponse<List<RoleView>> options() {
        return ApiResponse.ok(roleService.listAll());
    }

    @GetMapping("/permissions")
    @PreAuthorize("hasAnyAuthority('system:role:list', 'system:user:list')")
    public ApiResponse<List<SysPermission>> permissions() {
        return ApiResponse.ok(roleService.listPermissions());
    }

    @PostMapping("/roles")
    @PreAuthorize("hasAuthority('system:role:create')")
    public ApiResponse<Long> create(@Valid @RequestBody RoleRequest request,
                                    Authentication authentication,
                                    HttpServletRequest httpRequest) {
        Long id = roleService.create(request);
        auditService.record("ROLE_CREATED", "SUCCESS", actorId(authentication), actorName(authentication),
                "ROLE", String.valueOf(id), httpRequest);
        return ApiResponse.ok(id);
    }

    @PutMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('system:role:update')")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody RoleRequest request,
                                    Authentication authentication,
                                    HttpServletRequest httpRequest) {
        roleService.update(id, request);
        auditService.record("ROLE_UPDATED", "SUCCESS", actorId(authentication), actorName(authentication),
                "ROLE", String.valueOf(id), httpRequest);
        return ApiResponse.ok();
    }

    @DeleteMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('system:role:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id,
                                    Authentication authentication,
                                    HttpServletRequest httpRequest) {
        roleService.delete(id);
        auditService.record("ROLE_DELETED", "SUCCESS", actorId(authentication), actorName(authentication),
                "ROLE", String.valueOf(id), httpRequest);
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
