package com.approval.approval.entity;

import com.approval.common.BaseEntity;
import com.approval.common.JsonbStringTypeHandler;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "order_header_change", autoResultMap = true)
public class OrderHeaderChange extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private Integer changeNo;
    private Long deptId;
    private String deptName;
    private String title;
    private String invoiceNo;
    private LocalDate invoiceDate;
    private String currency;
    private BigDecimal totalAmount;
    private BigDecimal amountExTax;
    private BigDecimal taxAmount;
    private String reason;

    /** 通用：预算归属、成本中心、项目号、付款方式、紧急程度、附件数、关联单号。 */
    private Long budgetId;
    private String costCenter;
    private String projectCode;
    private String paymentMethod;
    private String urgency;
    private Integer attachmentCount;
    private String relatedOrderNo;

    /** 采购专属。 */
    private Long vendorId;
    private String vendorName;
    private String purchaseMode;
    private LocalDate expectArrivalDate;
    private String contractNo;
    private String paymentTerms;

    /** 费用报销专属。 */
    private String expenseCategory;
    private LocalDate expenseDate;
    private String payeeName;
    private String payeeAccount;
    private String reimbursementType;
    private BigDecimal loanOffsetAmount;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String businessFields;

    private Boolean isSynthetic;
    private String datasetVersion;
    private OffsetDateTime submittedAt;
}
