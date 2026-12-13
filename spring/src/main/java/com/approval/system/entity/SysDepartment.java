package com.approval.system.entity;

import com.approval.common.BaseEntity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dept")
public class SysDepartment extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private Long managerId;
    private Long parentId;
    private String ancestors;
    private Integer level;
    private String phone;
    private String email;
    private Integer status;
    private String description;

    @TableField("\"order\"")
    private Integer order;
}
