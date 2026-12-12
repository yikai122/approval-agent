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
@TableName("approval_step")
public class ApprovalStep extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requestId;
    private Integer stepNo;
    private String stepName;
    private Long approverId;
    private String approverName;
    private String status;
    private String comment;
    private OffsetDateTime decidedAt;
}
