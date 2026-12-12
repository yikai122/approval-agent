package com.approval.reference.entity;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 供应商参考数据（S20，V16 建表）。只读，写入只由导入脚本完成。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("approval_ref_vendor")
public class RefVendor extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String vendorCode;
    private String name;
    private String normalizedName;
    private Integer status;
    private String sourceSystem;
    private String sourceSnapshot;
    private String sourceRecordId;
    private String sourceChecksum;
    private Boolean isSynthetic;
}
