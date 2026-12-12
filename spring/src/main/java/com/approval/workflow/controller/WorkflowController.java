package com.approval.workflow.controller;

import com.approval.audit.AuditService;
import com.approval.common.ApiResponse;
import com.approval.security.LoginUser;
import com.approval.workflow.dto.WorkflowDetailView;
import com.approval.workflow.dto.WorkflowSummaryView;
import com.approval.workflow.service.WorkflowDefinitionService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/workflows")
@RequiredArgsConstructor
public class WorkflowController {

    private final WorkflowDefinitionService workflowService;
    private final AuditService auditService;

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
    public ApiResponse<Void> disable(@PathVariable Long id,
                                     Authentication authentication,
                                     HttpServletRequest request) {
        workflowService.disable(id);
        Long userId = authentication.getPrincipal() instanceof LoginUser user ? user.getId() : null;
        auditService.record("WORKFLOW_DISABLED", "SUCCESS", userId, authentication.getName(),
                "WORKFLOW", String.valueOf(id), request);
        return ApiResponse.ok();
    }
}
