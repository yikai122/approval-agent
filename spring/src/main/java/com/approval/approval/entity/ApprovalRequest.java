package com.approval.approval.entity;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("approval_request")
public class ApprovalRequest extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String title;
    private String category;
    private String content;
    private BigDecimal amount;
    private String status;
    private Long applicantId;
    private String applicantName;
    private Long departmentId;
    private String departmentName;
    private Integer currentStep;
    private Integer totalSteps;
    private Long currentApproverId;
    private OffsetDateTime submittedAt;
    private OffsetDateTime finishedAt;
}
