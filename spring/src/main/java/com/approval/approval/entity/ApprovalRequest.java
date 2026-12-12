package com.approval.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Data
@TableName("approval_request")
public class ApprovalRequest {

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
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private Integer deleted;
}
