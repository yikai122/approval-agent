package com.approval.approval.entity;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.OffsetDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("order_header")
public class OrderHeader extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String orderNo;
    private String orderType;
    private String documentStatus;
    private Long currentChangeId;
    private Long applicantId;
    private String applicantName;
    private Long deptId;
    private String deptName;
    private String status;
    private Integer currentStep;
    private Integer totalSteps;
    private Long currentApproverId;
    private OffsetDateTime submittedAt;
    private OffsetDateTime finishedAt;
}
