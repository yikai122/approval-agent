package com.approval.reference.service;

import com.approval.reference.dto.ReferenceViews;
import com.approval.reference.entity.RefBudget;
import com.approval.reference.entity.RefInvoice;
import com.approval.reference.entity.RefPolicy;
import com.approval.reference.entity.RefVendor;
import com.approval.reference.mapper.RefBudgetMapper;
import com.approval.reference.mapper.RefInvoiceMapper;
import com.approval.reference.mapper.RefPolicyMapper;
import com.approval.reference.mapper.RefVendorMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * 参考数据只读查询。参考层只由导入脚本写入，应用侧不提供写接口。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReferenceQueryService {

    private static final int MAX_LIMIT = 50;

    private final RefVendorMapper vendorMapper;
    private final RefInvoiceMapper invoiceMapper;
    private final RefBudgetMapper budgetMapper;
    private final RefPolicyMapper policyMapper;

    public List<ReferenceViews.Vendor> listVendors(String keyword) {
        String normalized = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        return vendorMapper.listByKeyword(normalized, MAX_LIMIT).stream()
                .map(this::toVendor)
                .toList();
    }

    public List<ReferenceViews.Invoice> listInvoices(Long vendorId) {
        return invoiceMapper.listByVendor(vendorId, MAX_LIMIT).stream()
                .map(this::toInvoice)
                .toList();
    }

    public ReferenceViews.Budget findBudget(Long deptId, String periodCode) {
        RefBudget budget = budgetMapper.findActive(deptId, periodCode);
        return budget == null ? null : toBudget(budget);
    }

    /**
     * 预算列表：供单据表单选择预算归属，两个过滤条件都可空。
     */
    public List<ReferenceViews.Budget> listBudgets(Long deptId, String periodCode) {
        String period = (periodCode == null || periodCode.isBlank()) ? null : periodCode.trim();
        return budgetMapper.listActive(deptId, period, MAX_LIMIT).stream()
                .map(this::toBudget)
                .toList();
    }

    public List<ReferenceViews.Policy> listPolicies(String policyCode) {
        return policyMapper.listByCode(policyCode, LocalDate.now(), MAX_LIMIT).stream()
                .map(this::toPolicy)
                .toList();
    }

    private ReferenceViews.Vendor toVendor(RefVendor v) {
        return new ReferenceViews.Vendor(v.getId(), v.getVendorCode(), v.getName(),
                v.getNormalizedName(), v.getStatus(), v.getIsSynthetic());
    }

    private ReferenceViews.Invoice toInvoice(RefInvoice i) {
        return new ReferenceViews.Invoice(i.getId(), i.getInvoiceNo(), i.getVendorId(),
                i.getAmount(), i.getCurrency(), i.getInvoiceDate(), i.getStatus());
    }

    private ReferenceViews.Budget toBudget(RefBudget b) {
        return new ReferenceViews.Budget(b.getId(), b.getDeptId(), b.getPeriodCode(),
                b.getTotalAmount(), b.getUsedAmount(), b.getVersionNo(), b.getStatus());
    }

    private ReferenceViews.Policy toPolicy(RefPolicy p) {
        return new ReferenceViews.Policy(p.getId(), p.getPolicyCode(), p.getTitle(),
                p.getVersionNo(), p.getEffectiveFrom(), p.getEffectiveTo(), p.getStatus(),
                p.getSourceName());
    }
}
