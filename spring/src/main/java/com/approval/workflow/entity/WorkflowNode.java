package com.approval.workflow.entity;

import com.approval.common.BaseEntity;
import com.approval.common.JsonbStringTypeHandler;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 节点库：可跨流程复用的节点定义。
 *
 * <p>{@code executorType} 取值 {@code MANUAL} 或 {@code AGENT}；
 * 人工节点的办理人配置见 {@link WorkflowNodeParticipant}，Agent 配置在 {@code config} 内。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "workflow_node", autoResultMap = true)
public class WorkflowNode extends BaseEntity {

    public static final String EXECUTOR_MANUAL = "MANUAL";
    public static final String EXECUTOR_AGENT = "AGENT";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String executorType;
    private String description;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String config;

    private Integer status;
}
