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
import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "order_item", autoResultMap = true)
public class OrderItem extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long changeId;
    private Integer seqNo;
    private String itemType;
    private String itemName;
    private String description;
    private BigDecimal quantity;
    private BigDecimal unitPrice;

    /** 通用：计量单位、规格型号、类目/科目、税率与金额拆分、折扣。 */
    private String unit;
    private String spec;
    private String categoryCode;
    private BigDecimal taxRate;
    private BigDecimal amountExTax;
    private BigDecimal taxAmount;
    private BigDecimal discountAmount;

    /** 采购专属。 */
    private String materialCode;
    private Boolean assetFlag;

    /** 费用报销专属：一张报销单可包含多天、多类费用。 */
    private LocalDate expenseDate;

    private BigDecimal amount;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String businessFields;
}
