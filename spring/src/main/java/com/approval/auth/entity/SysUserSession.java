package com.approval.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 在线会话元数据；session_id 只存哈希，不存原始 Cookie 值。
 */
@Data
@TableName("sys_user_session")
public class SysUserSession {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String uuid;
    private String sessionIdHash;
    private Long userId;
    private String ip;
    private String userAgent;
    private OffsetDateTime loginTime;
    private OffsetDateTime lastAccessTime;
    private OffsetDateTime expiresTime;
    private OffsetDateTime revokedTime;
    private Long revokedBy;
}
