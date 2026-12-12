package com.approval.reference.service;

import com.approval.reference.dto.ReferenceViews;
import com.approval.reference.entity.RefBudget;
import com.approval.reference.entity.RefPolicy;
import com.approval.reference.entity.RefVendor;
import com.approval.reference.mapper.RefBudgetMapper;
import com.approval.reference.mapper.RefInvoiceMapper;
import com.approval.reference.mapper.RefPolicyMapper;
import com.approval.reference.mapper.RefVendorMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReferenceQueryServiceTest {

    @Mock
    private RefVendorMapper vendorMapper;
    @Mock
    private RefInvoiceMapper invoiceMapper;
    @Mock
    private RefBudgetMapper budgetMapper;
    @Mock
    private RefPolicyMapper policyMapper;

    @InjectMocks
    private ReferenceQueryService service;

    @Test
    void blankKeywordIsPassedAsNull() {
        when(vendorMapper.listByKeyword(isNull(), eq(50))).thenReturn(List.of(vendor()));

        List<ReferenceViews.Vendor> result = service.listVendors("   ");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).vendorCode()).isEqualTo("V001");
        assertThat(result.get(0).normalizedName()).isEqualTo("华为技术");
    }

    @Test
    void missingBudgetReturnsNull() {
        when(budgetMapper.findActive(7L, "2026-Q4")).thenReturn(null);

        assertThat(service.findBudget(7L, "2026-Q4")).isNull();
    }

    @Test
    void budgetIsMappedWithAmounts() {
        when(budgetMapper.findActive(7L, "2026-Q4")).thenReturn(budget());

        ReferenceViews.Budget view = service.findBudget(7L, "2026-Q4");

        assertThat(view).isNotNull();
        assertThat(view.totalAmount()).isEqualByComparingTo("100000.00");
        assertThat(view.usedAmount()).isEqualByComparingTo("25000.00");
        assertThat(view.versionNo()).isEqualTo(2);
    }

    @Test
    void policiesAreMappedAndFilteredByDate() {
        when(policyMapper.listByCode(eq("POL-001"), any(LocalDate.class), eq(50)))
                .thenReturn(List.of(policy()));

        List<ReferenceViews.Policy> result = service.listPolicies("POL-001");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).policyCode()).isEqualTo("POL-001");
        assertThat(result.get(0).status()).isEqualTo(1);
        assertThat(result.get(0).effectiveFrom()).isEqualTo(LocalDate.of(2026, 1, 1));
    }

    private RefVendor vendor() {
        RefVendor v = new RefVendor();
        v.setId(1L);
        v.setVendorCode("V001");
        v.setName("华为技术有限公司");
        v.setNormalizedName("华为技术");
        v.setStatus(0);
        v.setIsSynthetic(false);
        return v;
    }

    private RefBudget budget() {
        RefBudget b = new RefBudget();
        b.setId(3L);
        b.setDeptId(7L);
        b.setPeriodCode("2026-Q4");
        b.setTotalAmount(new BigDecimal("100000.00"));
        b.setUsedAmount(new BigDecimal("25000.00"));
        b.setVersionNo(2);
        b.setStatus(0);
        return b;
    }

    private RefPolicy policy() {
        RefPolicy p = new RefPolicy();
        p.setId(9L);
        p.setPolicyCode("POL-001");
        p.setTitle("差旅报销制度");
        p.setVersionNo(1);
        p.setEffectiveFrom(LocalDate.of(2026, 1, 1));
        p.setEffectiveTo(LocalDate.of(2026, 12, 31));
        p.setStatus(1);
        p.setSourceName("财务部");
        return p;
    }
}
