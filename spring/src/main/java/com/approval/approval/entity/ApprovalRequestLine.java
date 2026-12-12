package com.approval.approval.entity;

import com.approval.common.BaseEntity;
import com.approval.common.JsonbStringTypeHandler;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "approval_request_line", autoResultMap = true)
public class ApprovalRequestLine extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requestRevisionId;
    private Integer lineNo;
    private String lineType;
    private String itemName;
    private String description;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String businessFields;
}
