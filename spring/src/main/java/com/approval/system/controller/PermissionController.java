package com.approval.system.controller;

import com.approval.audit.Audit;
import com.approval.common.ApiResponse;
import com.approval.system.dto.MenuView;
import com.approval.system.dto.PermissionRequest;
import com.approval.system.service.PermissionService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/system/permissions")
@RequiredArgsConstructor
public class PermissionController {

    private final PermissionService permissionService;

    @GetMapping("/tree")
    @PreAuthorize("hasAuthority('system:permission:list')")
    public ApiResponse<List<MenuView>> tree() {
        return ApiResponse.ok(permissionService.listTree());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:permission:create')")
    @Audit(eventType = "PERMISSION_CREATED", module = "菜单与权限", action = "新增资源",
            targetType = "PERMISSION", targetId = "#result")
    public ApiResponse<Long> create(@Valid @RequestBody PermissionRequest request) {
        return ApiResponse.ok(permissionService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('system:permission:update')")
    @Audit(eventType = "PERMISSION_UPDATED", module = "菜单与权限", action = "修改资源",
            targetType = "PERMISSION", targetId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id, @Valid @RequestBody PermissionRequest request) {
        permissionService.update(id, request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:permission:delete')")
    @Audit(eventType = "PERMISSION_DELETED", module = "菜单与权限", action = "删除资源",
            targetType = "PERMISSION", targetId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        permissionService.delete(id);
        return ApiResponse.ok();
    }
}
