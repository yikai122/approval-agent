package com.approval.system.controller;

import com.approval.audit.Audit;
import com.approval.common.ApiResponse;
import com.approval.common.PageResult;
import com.approval.system.dto.PostRequest;
import com.approval.system.dto.PostView;
import com.approval.system.service.PostService;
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
@RequestMapping("/api/system/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;

    @GetMapping
    @PreAuthorize("hasAuthority('system:post:list')")
    public ApiResponse<PageResult<PostView>> page(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(postService.page(Math.max(page, 1), Math.min(Math.max(size, 1), 100), keyword));
    }

    @GetMapping("/options")
    @PreAuthorize("hasAnyAuthority('system:post:list', 'system:user:list')")
    public ApiResponse<List<PostView>> options() {
        return ApiResponse.ok(postService.listAll());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:post:create')")
    @Audit(eventType = "POST_CREATED", module = "岗位管理", action = "新增岗位",
            targetType = "POST", targetId = "#result")
    public ApiResponse<Long> create(@Valid @RequestBody PostRequest request) {
        return ApiResponse.ok(postService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('system:post:update')")
    @Audit(eventType = "POST_UPDATED", module = "岗位管理", action = "修改岗位",
            targetType = "POST", targetId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id, @Valid @RequestBody PostRequest request) {
        postService.update(id, request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:post:delete')")
    @Audit(eventType = "POST_DELETED", module = "岗位管理", action = "删除岗位",
            targetType = "POST", targetId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        postService.delete(id);
        return ApiResponse.ok();
    }
}
