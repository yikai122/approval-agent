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
@TableName(value = "workflow_transition", autoResultMap = true)
public class WorkflowTransition extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long flowVersionId;
    private Long fromNodeId;
    private Long toNodeId;
    private String conditionType;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String conditionExpr;

    private Integer priority;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String extendedConfig;
}
