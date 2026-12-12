package com.approval.approval.entity;

import com.approval.common.BaseEntity;
import com.approval.common.JsonbStringTypeHandler;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.OffsetDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "work_effort_party_assignment", autoResultMap = true)
public class WorkEffortPartyAssignment extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long instanceId;
    private Long nodeInstanceId;
    private Long changeId;
    private Long decisionId;
    private String creationReason;
    private String handoffSummary;
    private String summarySource;
    private String summaryVersion;
    private Integer roundNo;
    private Long assigneeUserId;
    private String assigneeName;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String assigneeSnapshot;

    private String status;
    private String closeReason;
    private Integer actionVersion;
    private OffsetDateTime completedAt;
}
