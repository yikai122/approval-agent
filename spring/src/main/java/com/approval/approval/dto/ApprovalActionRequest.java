package com.approval.approval.dto;

import jakarta.validation.constraints.Size;

public record ApprovalActionRequest(
        @Size(max = 500, message = "意见过长")
        String comment
) {
}
