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
@TableName(value = "work_effort_node", autoResultMap = true)
public class WorkEffortNode extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long instanceId;
    private Long flowVersionId;
    private Integer flowVersionNo;
    private Long nodeDefinitionId;
    private String nodeCode;
    private String nodeType;
    private String nodeName;
    private Integer nodeOrder;
    private Long changeId;
    private Integer roundNo;
    private String completionMode;
    private String state;
    private OffsetDateTime startedAt;
    private OffsetDateTime finishedAt;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String resultSummary;
}
