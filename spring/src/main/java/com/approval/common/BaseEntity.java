package com.approval.common;

import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 业务表公共字段，对齐 docs/external/dbdd.md 第 2 章。
 * 关联表（sys_user_roles / sys_role_permission）不使用本类。
 */
@Data
public abstract class BaseEntity {

    private String uuid;
    private Boolean isDeleted;
    private OffsetDateTime deletedTime;
    private OffsetDateTime createdTime;
    private OffsetDateTime updatedTime;
    private Long createdId;
    private Long updatedId;
    private Long deletedId;
}
