package com.approval.workflow.entity;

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
@TableName(value = "workflow_process", autoResultMap = true)
public class WorkflowProcess extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long flowId;
    private Integer versionNo;
    private String status;
    private String startNodeCode;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String definitionSnapshot;

    private OffsetDateTime publishedAt;
}
