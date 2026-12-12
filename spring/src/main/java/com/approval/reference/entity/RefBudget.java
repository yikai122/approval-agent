package com.approval.reference.entity;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 部门预算参考数据（S22，V16 建表）。只读。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("approval_ref_budget")
public class RefBudget extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long deptId;
    private String periodCode;
    private BigDecimal totalAmount;
    private BigDecimal usedAmount;
    private Integer versionNo;
    private Integer status;
    private Boolean isSynthetic;
}
