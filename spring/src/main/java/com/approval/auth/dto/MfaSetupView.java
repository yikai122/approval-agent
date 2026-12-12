package com.approval.auth.dto;

public record MfaSetupView(String secret, String otpauthUri) {
}
