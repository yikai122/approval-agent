package com.approval.approval.dto;

import java.math.BigDecimal;

public record OrderItemView(
        Integer seqNo,
        String itemName,
        String description,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal amount
) {
}
