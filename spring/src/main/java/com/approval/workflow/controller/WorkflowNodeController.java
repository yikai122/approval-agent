package com.approval.workflow.controller;

import com.approval.audit.Audit;
import com.approval.common.ApiResponse;
import com.approval.workflow.dto.NodeLibraryRequest;
import com.approval.workflow.dto.NodeLibraryView;
import com.approval.workflow.service.WorkflowNodeService;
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
@RequestMapping("/api/workflow-nodes")
@RequiredArgsConstructor
public class WorkflowNodeController {

    private final WorkflowNodeService nodeService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('workflow:node:list', 'workflow:list')")
    public ApiResponse<List<NodeLibraryView>> list() {
        return ApiResponse.ok(nodeService.list());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('workflow:node:list', 'workflow:list')")
    public ApiResponse<NodeLibraryView> get(@PathVariable Long id) {
        return ApiResponse.ok(nodeService.get(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('workflow:node:create')")
    @Audit(eventType = "NODE_CREATED", module = "节点管理", action = "新增节点",
            targetType = "WORKFLOW_NODE", targetId = "#result")
    public ApiResponse<Long> create(@Valid @RequestBody NodeLibraryRequest body) {
        return ApiResponse.ok(nodeService.create(body));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('workflow:node:update')")
    @Audit(eventType = "NODE_UPDATED", module = "节点管理", action = "修改节点",
            targetType = "WORKFLOW_NODE", targetId = "#id")
    public ApiResponse<Void> update(@PathVariable Long id, @Valid @RequestBody NodeLibraryRequest body) {
        nodeService.update(id, body);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('workflow:node:delete')")
    @Audit(eventType = "NODE_DELETED", module = "节点管理", action = "删除节点",
            targetType = "WORKFLOW_NODE", targetId = "#id")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        nodeService.delete(id);
        return ApiResponse.ok();
    }
}
