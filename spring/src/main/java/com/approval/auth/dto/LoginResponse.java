package com.approval.auth.dto;

public record LoginResponse(boolean mfaRequired, CurrentUserView user) {

    public static LoginResponse requireMfa() {
        return new LoginResponse(true, null);
    }

    public static LoginResponse authenticated(CurrentUserView user) {
        return new LoginResponse(false, user);
    }
}
