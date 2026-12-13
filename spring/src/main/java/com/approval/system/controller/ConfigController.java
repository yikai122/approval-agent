package com.approval.system.controller;

import com.approval.audit.Audit;
import com.approval.common.ApiResponse;
import com.approval.common.PageResult;
import com.approval.system.dto.ConfigRequest;
import com.approval.system.dto.ConfigView;
import com.approval.system.service.ConfigService;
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

@RestController
@RequestMapping("/api/system/configs")
@RequiredArgsConstructor
public class ConfigController {

    private final ConfigService configService;

    @GetMapping
    @PreAuthorize("hasAuthority('system:config:list')")
    public ApiResponse<PageResult<ConfigView>> page(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(configService.page(Math.max(page, 1), Math.min(Math.max(size, 1), 100), keyword));
    }

    @GetMapping("/by-key/{configKey}")
    @PreAuthorize("hasAuthority('system:config:list')")
    public ApiResponse<ConfigView> byKey(@PathVariable String configKey) {
        return ApiResponse.ok(configService.getByKey(configKey));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:config:create')")
    @Audit(eventType = "CONFIG_CREATED", module = "参数配置", action = "新增参数",
            targetType = "CONFIG", targetId = "#result")
    public ApiResponse<Long> create(@Valid @RequestBody ConfigRequest request) {
        return ApiResponse.ok(configService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('system:config:update')")
    @Audit(eventType = "CONFIG_UPDATED", module = "参数配置", action = "修改参数",
            targetType = "CONFIG", targetId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id, @Valid @RequestBody ConfigRequest request) {
        configService.update(id, request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:config:delete')")
    @Audit(eventType = "CONFIG_DELETED", module = "参数配置", action = "删除参数",
            targetType = "CONFIG", targetId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        configService.delete(id);
        return ApiResponse.ok();
    }
}
