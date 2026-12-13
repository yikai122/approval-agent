package com.approval.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 密码历史，只追加；用于最近 N 次密码不可复用。
 */
@Data
@TableName("sys_password_history")
public class SysPasswordHistory {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String passwordHash;
    private OffsetDateTime createdTime;
}
