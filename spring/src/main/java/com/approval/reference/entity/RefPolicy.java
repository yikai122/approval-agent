package com.approval.reference.entity;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 公开制度文本版本（S23，V16 建表）。只读。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("approval_ref_policy")
public class RefPolicy extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String policyCode;
    private String title;
    private Integer versionNo;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private String content;
    private String sourceName;
    private String sourceUrl;
    private String checksum;
    private Integer status;
}
