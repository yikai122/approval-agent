package com.approval.reference.controller;

import com.approval.common.ApiResponse;
import com.approval.reference.dto.ReferenceViews;
import com.approval.reference.service.ReferenceQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 参考数据只读接口。参考层只由导入脚本写入，不提供写接口。
 * 权限复用 order:view：参考数据只服务于单据查看与审批判断。
 */
@RestController
@RequestMapping("/api/reference")
@RequiredArgsConstructor
public class ReferenceController {

    private final ReferenceQueryService referenceService;

    @GetMapping("/vendors")
    @PreAuthorize("hasAuthority('order:view')")
    public ApiResponse<List<ReferenceViews.Vendor>> vendors(
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(referenceService.listVendors(keyword));
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasAuthority('order:view')")
    public ApiResponse<List<ReferenceViews.Invoice>> invoices(@RequestParam Long vendorId) {
        return ApiResponse.ok(referenceService.listInvoices(vendorId));
    }

    @GetMapping("/budgets")
    @PreAuthorize("hasAuthority('order:view')")
    public ApiResponse<ReferenceViews.Budget> budget(@RequestParam Long deptId,
                                                     @RequestParam String periodCode) {
        return ApiResponse.ok(referenceService.findBudget(deptId, periodCode));
    }

    @GetMapping("/policies")
    @PreAuthorize("hasAuthority('order:view')")
    public ApiResponse<List<ReferenceViews.Policy>> policies(
            @RequestParam(required = false) String policyCode) {
        return ApiResponse.ok(referenceService.listPolicies(policyCode));
    }
}
