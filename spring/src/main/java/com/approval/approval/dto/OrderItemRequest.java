package com.approval.approval.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 单据体行请求。单价为不含税单价，金额由服务端重算：
 * 不含税金额 = 数量 × 单价 - 折扣，税额 = 不含税金额 × 税率，价税合计 = 两者相加。
 */
public record OrderItemRequest(
        @NotBlank(message = "请输入项目名称")
        @Size(max = 255, message = "项目名称过长")
        String itemName,

        @Size(max = 500, message = "说明过长")
        String description,

        @NotNull(message = "请输入数量")
        @DecimalMin(value = "0.0001", message = "数量必须大于 0")
        BigDecimal quantity,

        @NotNull(message = "请输入单价")
        @DecimalMin(value = "0", message = "单价不能为负数")
        BigDecimal unitPrice,

        /** 计量单位：采购行提交时必填。 */
        @Size(max = 16, message = "计量单位过长")
        String unit,

        @Size(max = 255, message = "规格型号过长")
        String spec,

        @Size(max = 64, message = "类目/科目过长")
        String categoryCode,

        @Size(max = 64, message = "物料编码过长")
        String materialCode,

        @DecimalMin(value = "0", message = "税率不能为负数")
        @DecimalMax(value = "0.9999", message = "税率必须在 0 到 1 之间")
        BigDecimal taxRate,

        @DecimalMin(value = "0", message = "折扣金额不能为负数")
        BigDecimal discountAmount,

        Boolean assetFlag,

        LocalDate expenseDate
) {
}
