package com.approval.system.controller;

import com.approval.audit.Audit;
import com.approval.common.ApiResponse;
import com.approval.common.PageResult;
import com.approval.system.dto.PermissionView;
import com.approval.system.dto.RoleRequest;
import com.approval.system.dto.RoleView;
import com.approval.system.service.RoleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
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
    public ApiResponse<List<PermissionView>> permissions() {
        return ApiResponse.ok(roleService.listPermissions());
    }

    @PostMapping("/roles")
    @PreAuthorize("hasAuthority('system:role:create')")
    @Audit(eventType = "ROLE_CREATED", module = "角色管理", action = "新增角色",
            targetType = "ROLE", targetId = "#result")
    public ApiResponse<Long> create(@Valid @RequestBody RoleRequest request) {
        return ApiResponse.ok(roleService.create(request));
    }

    @PutMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('system:role:update')")
    @Audit(eventType = "ROLE_UPDATED", module = "角色管理", action = "修改角色",
            targetType = "ROLE", targetId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id, @Valid @RequestBody RoleRequest request) {
        roleService.update(id, request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('system:role:delete')")
    @Audit(eventType = "ROLE_DELETED", module = "角色管理", action = "删除角色",
            targetType = "ROLE", targetId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        roleService.delete(id);
        return ApiResponse.ok();
    }
}
