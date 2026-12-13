package com.approval.system.controller;

import com.approval.audit.Audit;
import com.approval.common.ApiResponse;
import com.approval.system.dto.DepartmentRequest;
import com.approval.system.dto.DepartmentView;
import com.approval.system.service.DepartmentService;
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
@RequestMapping("/api/system/departments")
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentService departmentService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('system:dept:list', 'system:user:list')")
    public ApiResponse<List<DepartmentView>> list() {
        return ApiResponse.ok(departmentService.list());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:dept:create')")
    @Audit(eventType = "DEPARTMENT_CREATED", module = "部门管理", action = "新增部门",
            targetType = "DEPARTMENT", targetId = "#result")
    public ApiResponse<Long> create(@Valid @RequestBody DepartmentRequest body) {
        return ApiResponse.ok(departmentService.create(body));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('system:dept:update')")
    @Audit(eventType = "DEPARTMENT_UPDATED", module = "部门管理", action = "修改部门",
            targetType = "DEPARTMENT", targetId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id, @Valid @RequestBody DepartmentRequest body) {
        departmentService.update(id, body);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:dept:delete')")
    @Audit(eventType = "DEPARTMENT_DELETED", module = "部门管理", action = "删除部门",
            targetType = "DEPARTMENT", targetId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        departmentService.delete(id);
        return ApiResponse.ok();
    }
}
