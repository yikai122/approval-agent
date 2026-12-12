package com.approval.audit;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_audit_log")
public class SysAuditLog extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String eventType;
    private Long actorId;
    private String actorName;
    private String targetType;
    private String targetId;
    private String ip;
    private String userAgent;
    private String result;
    private String detail;
}
