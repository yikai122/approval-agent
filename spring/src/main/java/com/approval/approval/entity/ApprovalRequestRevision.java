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
@TableName(value = "approval_request_revision", autoResultMap = true)
public class ApprovalRequestRevision extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requestId;
    private Integer revisionNo;
    private Long applicantDeptId;
    private String title;
    private String invoiceNo;
    private LocalDate invoiceDate;
    private String currency;
    private BigDecimal totalAmount;
    private String reason;
    
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String businessFields;
    private Boolean isSynthetic;
    private String datasetVersion;
    private OffsetDateTime submittedAt;
}
