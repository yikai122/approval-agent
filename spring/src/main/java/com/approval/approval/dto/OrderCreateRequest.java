package com.approval.approval.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 建单/改单请求。
 *
 * <p>字段分三层：通用字段（两类单据都用）、采购专属、费用报销专属。类型专属字段在暂存时允许为空，
 * 提交时由 {@code OrderDocumentService#validateForSubmit} 按单据类型校验最小必填集合。
 *
 * <p>金额不信任前端：单价按不含税口径，税额与合计都在服务端重算。
 * 供应商名称等快照字段不接受前端传入，只由服务端按 id 解析。
 */
public record OrderCreateRequest(
        @NotBlank(message = "请输入标题")
        @Size(max = 200, message = "标题过长")
        String title,

        @NotBlank(message = "请选择单据类型")
        @Pattern(regexp = "PURCHASE|EXPENSE_REIMBURSEMENT", message = "单据类型不合法")
        String orderType,

        @Size(max = 2000, message = "说明过长")
        String reason,

        @Size(max = 64, message = "发票号过长")
        String invoiceNo,

        LocalDate invoiceDate,

        // ---- 通用字段 ----
        @Size(max = 64, message = "关联单号过长")
        String relatedOrderNo,

        @Size(max = 64, message = "成本中心过长")
        String costCenter,

        @Size(max = 64, message = "项目号过长")
        String projectCode,

        @Pattern(regexp = "TRANSFER|CHECK|CASH|MONTHLY|PREPAY|OTHER", message = "付款方式不合法")
        String paymentMethod,

        @Pattern(regexp = "LOW|NORMAL|HIGH|URGENT", message = "紧急程度不合法")
        String urgency,

        Long budgetId,

        // ---- 采购专属 ----
        Long vendorId,

        @Pattern(regexp = "DIRECT|INQUIRY|TENDER|FRAMEWORK", message = "采购方式不合法")
        String purchaseMode,

        LocalDate expectArrivalDate,

        @Size(max = 64, message = "合同号过长")
        String contractNo,

        @Size(max = 64, message = "付款账期过长")
        String paymentTerms,

        // ---- 费用报销专属 ----
        @Pattern(regexp = "TRAVEL|OFFICE|ENTERTAIN|TRANSPORT|OTHER", message = "费用类别不合法")
        String expenseCategory,

        LocalDate expenseDate,

        @Size(max = 64, message = "收款人过长")
        String payeeName,

        @Size(max = 64, message = "收款账号过长")
        String payeeAccount,

        @Pattern(regexp = "PUBLIC|PRIVATE", message = "报销类型不合法")
        String reimbursementType,

        @DecimalMin(value = "0", message = "借款冲销金额不能为负数")
        BigDecimal loanOffsetAmount,

        Integer attachmentCount,

        @Valid
        List<OrderItemRequest> items
) {
}
