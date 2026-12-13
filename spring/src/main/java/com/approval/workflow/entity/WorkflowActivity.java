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
@TableName(value = "workflow_activity", autoResultMap = true)
public class WorkflowActivity extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long flowVersionId;
    private Long nodeId;
    private String nodeCode;
    private String nodeType;
    private String name;

    @TableField("\"order\"")
    private Integer order;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String config;
}
