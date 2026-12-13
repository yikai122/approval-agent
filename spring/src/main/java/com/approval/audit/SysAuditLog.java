package com.approval.audit;

import com.approval.common.BaseEntity;
import com.approval.common.JsonbStringTypeHandler;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 审计日志（只追加）。认证事件与业务操作同表，用 category 区分。
 * <p>
 * 不使用逻辑删除：审计行不允许更新或删除，数据库侧对 approval_app 撤销了 UPDATE/DELETE。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_audit_log")
public class SysAuditLog extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String category;
    private String eventType;
    private String module;
    private String action;
    private Long actorId;
    private String actorName;
    private String targetType;
    private String targetId;
    private String ip;
    private String userAgent;
    private String result;
    private String detail;
    private String requestMethod;
    private String requestUri;
    private Integer httpStatus;
    private Integer durationMs;
    private String errorCode;
    private String errorMsg;
    private String traceId;

    /** 结构化上下文：{"before":{...},"after":{...}}。 */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String extra;
}
