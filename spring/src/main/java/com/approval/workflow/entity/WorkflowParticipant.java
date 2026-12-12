package com.approval.workflow.entity;

import com.approval.common.BaseEntity;
import com.approval.common.JsonbStringTypeHandler;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "workflow_participant", autoResultMap = true)
public class WorkflowParticipant extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long flowVersionId;
    private Long nodeDefinitionId;
    private String ruleType;
    private Long sourceId;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String fallbackConfig;

    private Integer priority;
    private Integer status;
}
