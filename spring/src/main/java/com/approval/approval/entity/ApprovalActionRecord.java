package com.approval.approval.entity;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("approval_action_record")
public class ApprovalActionRecord extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long instanceId;
    private Long nodeInstanceId;
    private Long taskId;
    private Long requestRevisionId;
    private String actorType;
    private String actorId;
    private Long operatorUserId;
    private Long agentRunId;
    private String draftRef;
    private String actionType;
    private String opinion;
    private String fromState;
    private String toState;
    private String idempotencyKey;
}
