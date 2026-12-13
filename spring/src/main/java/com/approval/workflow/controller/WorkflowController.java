package com.approval.workflow.controller;

import com.approval.audit.Audit;
import com.approval.common.ApiResponse;
import com.approval.workflow.dto.FlowPackageRequest;
import com.approval.workflow.dto.WorkflowDetailView;
import com.approval.workflow.dto.WorkflowSummaryView;
import com.approval.workflow.dto.WorkflowVersionSaveRequest;
import com.approval.workflow.dto.WorkflowVersionView;
import com.approval.workflow.service.WorkflowDefinitionService;
import com.approval.workflow.service.WorkflowDesignService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/workflows")
@RequiredArgsConstructor
public class WorkflowController {

    private final WorkflowDefinitionService workflowService;
    private final WorkflowDesignService designService;

    @GetMapping
    @PreAuthorize("hasAuthority('workflow:list')")
    public ApiResponse<List<WorkflowSummaryView>> list() {
        return ApiResponse.ok(workflowService.list());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('workflow:list')")
    public ApiResponse<WorkflowDetailView> detail(@PathVariable Long id) {
        return ApiResponse.ok(workflowService.detail(id));
    }

    @PostMapping("/{id}/disable")
    @PreAuthorize("hasAuthority('workflow:update')")
    @Audit(eventType = "WORKFLOW_DISABLED", module = "流程管理", action = "停用流程",
            targetType = "WORKFLOW", targetId = "#id")
    public ApiResponse<Void> disable(@PathVariable Long id) {
        workflowService.disable(id);
        return ApiResponse.ok();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('workflow:update')")
    @Audit(eventType = "WORKFLOW_CREATED", module = "流程管理", action = "新增流程",
            targetType = "WORKFLOW", targetId = "#result")
    public ApiResponse<Long> createPackage(@Valid @RequestBody FlowPackageRequest body) {
        return ApiResponse.ok(designService.createPackage(body));
    }

    @PostMapping("/{id}/versions")
    @PreAuthorize("hasAuthority('workflow:update')")
    @Audit(eventType = "WORKFLOW_VERSION_CREATED", module = "流程管理", action = "新建版本",
            targetType = "WORKFLOW_VERSION", targetId = "#result")
    public ApiResponse<Long> createVersion(@PathVariable Long id) {
        return ApiResponse.ok(designService.createVersion(id));
    }

    @GetMapping("/versions/{versionId}")
    @PreAuthorize("hasAnyAuthority('workflow:list', 'workflow:update')")
    public ApiResponse<WorkflowVersionView> versionDetail(@PathVariable Long versionId) {
        return ApiResponse.ok(designService.versionDetail(versionId));
    }

    @PutMapping("/versions/{versionId}")
    @PreAuthorize("hasAuthority('workflow:update')")
    @Audit(eventType = "WORKFLOW_VERSION_SAVED", module = "流程管理", action = "保存版本",
            targetType = "WORKFLOW_VERSION", targetId = "#versionId")
    public ApiResponse<Void> saveVersion(@PathVariable Long versionId,
                                         @Valid @RequestBody WorkflowVersionSaveRequest body) {
        designService.saveVersion(versionId, body);
        return ApiResponse.ok();
    }

    @PostMapping("/versions/{versionId}/publish")
    @PreAuthorize("hasAuthority('workflow:update')")
    @Audit(eventType = "WORKFLOW_VERSION_PUBLISHED", module = "流程管理", action = "发布版本",
            targetType = "WORKFLOW_VERSION", targetId = "#versionId")
    public ApiResponse<Void> publish(@PathVariable Long versionId) {
        designService.publish(versionId);
        return ApiResponse.ok();
    }
}
