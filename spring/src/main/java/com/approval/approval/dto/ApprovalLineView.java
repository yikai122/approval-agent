package com.approval.approval.dto;

import java.math.BigDecimal;

public record ApprovalLineView(
        Integer lineNo,
        String itemName,
        String description,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal amount
) {
}
