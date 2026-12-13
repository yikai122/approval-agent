package com.approval.approval.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 单据体行视图。amount 为价税合计，amountExTax 为不含税金额，taxAmount 为税额。
 */
public record OrderItemView(
        Integer seqNo,
        String itemName,
        String description,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal amount,
        String unit,
        String spec,
        String categoryCode,
        String materialCode,
        BigDecimal taxRate,
        BigDecimal amountExTax,
        BigDecimal taxAmount,
        BigDecimal discountAmount,
        Boolean assetFlag,
        LocalDate expenseDate
) {
}
