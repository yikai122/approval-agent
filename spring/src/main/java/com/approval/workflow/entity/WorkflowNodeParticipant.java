package com.approval.workflow.entity;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 人工节点的办理人配置：选人（USER）或选部门（DEPT）。
 *
 * <p>{@code DEPT} 规则下由 {@code deptScope} 决定取部门主管还是部门全员；
 * {@code allowSelfApproval} 关闭时，申请人本人不会收到该节点的待办。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("workflow_node_participant")
public class WorkflowNodeParticipant extends BaseEntity {

    public static final String RULE_USER = "USER";
    public static final String RULE_DEPT = "DEPT";
    public static final String RULE_ROLE = "ROLE";
    public static final String SCOPE_MANAGER = "MANAGER";
    public static final String SCOPE_ALL = "ALL";

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long nodeId;
    private String ruleType;
    private Long sourceId;
    private String deptScope;
    private Boolean allowSelfApproval;
    private Integer priority;
    private Integer status;
}
