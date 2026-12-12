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
@TableName(value = "approval_instance", autoResultMap = true)
public class ApprovalInstance extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requestId;
    private Long flowVersionId;
    private String flowCode;
    private Integer flowVersionNo;
    
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String flowDefinitionSnapshot;
    private String currentState;
    private Long currentNodeInstanceId;
    private Integer stateVersion;
    private String currentNodeCode;
    private Long currentRequestRevisionId;
    private Integer roundNo;
    private OffsetDateTime deadlineAt;
    private String terminalReason;
    
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String variables;
    private OffsetDateTime startedAt;
    private OffsetDateTime closedAt;
}
