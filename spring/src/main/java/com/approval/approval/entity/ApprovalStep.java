package com.approval.approval.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

@Data
@TableName("approval_step")
public class ApprovalStep {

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
    private OffsetDateTime createdAt;
}
