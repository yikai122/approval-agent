package com.approval.system.entity;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.OffsetDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String password;
    private String nickname;
    private String email;
    private String phone;
    private Long departmentId;
    private Integer status;
    private Integer failedAttempts;
    private OffsetDateTime lockedUntil;
    private Boolean mfaEnabled;
    private String mfaSecret;
    private Long mfaLastWindow;
    private OffsetDateTime lastLoginAt;
}
