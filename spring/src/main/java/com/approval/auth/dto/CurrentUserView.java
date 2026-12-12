package com.approval.auth.dto;

import java.util.List;

public record CurrentUserView(
        Long id,
        String username,
        String nickname,
        boolean mfaEnabled,
        List<String> roles,
        List<String> permissions
) {
}
