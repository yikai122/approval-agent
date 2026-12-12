package com.approval.system.controller;

import com.approval.audit.AuditService;
import com.approval.common.ApiResponse;
import com.approval.security.LoginUser;
import com.approval.system.dto.DepartmentRequest;
import com.approval.system.dto.DepartmentView;
import com.approval.system.service.DepartmentService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/system/departments")
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentService departmentService;
    private final AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('system:dept:list', 'system:user:list')")
    public ApiResponse<List<DepartmentView>> list() {
        return ApiResponse.ok(departmentService.list());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:dept:create')")
    public ApiResponse<Long> create(@Valid @RequestBody DepartmentRequest body,
                                    Authentication authentication,
                                    HttpServletRequest request) {
        Long id = departmentService.create(body);
        auditService.record("DEPARTMENT_CREATED", "SUCCESS", actorId(authentication),
                actorName(authentication), "DEPARTMENT", String.valueOf(id), request);
        return ApiResponse.ok(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('system:dept:update')")
    public ApiResponse<Void> update(@PathVariable Long id,
                                    @Valid @RequestBody DepartmentRequest body,
                                    Authentication authentication,
                                    HttpServletRequest request) {
        departmentService.update(id, body);
        auditService.record("DEPARTMENT_UPDATED", "SUCCESS", actorId(authentication),
                actorName(authentication), "DEPARTMENT", String.valueOf(id), request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:dept:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id,
                                    Authentication authentication,
                                    HttpServletRequest request) {
        departmentService.delete(id);
        auditService.record("DEPARTMENT_DELETED", "SUCCESS", actorId(authentication),
                actorName(authentication), "DEPARTMENT", String.valueOf(id), request);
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
