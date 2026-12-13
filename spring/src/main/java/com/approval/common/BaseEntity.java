package com.approval.common;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 业务表公共字段，对齐 docs/external/dbdd.md 第 2 章。
 * 关联表（sys_user_role / sys_role_permission）不使用本类。
 * <p>
 * fill 标注是 {@link com.baomidou.mybatisplus.core.handlers.MetaObjectHandler} 生效的前提：
 * 没有 {@code @TableField(fill = ...)} 时 strictInsertFill / strictUpdateFill 会直接跳过。
 */
@Data
public abstract class BaseEntity {

    @TableField(fill = FieldFill.INSERT)
    private String uuid;

    @TableField(fill = FieldFill.INSERT)
    private Boolean isDeleted;

    private OffsetDateTime deletedTime;

    @TableField(fill = FieldFill.INSERT)
    private OffsetDateTime createdTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private OffsetDateTime updatedTime;

    @TableField(fill = FieldFill.INSERT)
    private Long createdId;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedId;

    private Long deletedId;
}
