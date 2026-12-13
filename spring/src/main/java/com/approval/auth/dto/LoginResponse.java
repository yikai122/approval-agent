package com.approval.auth.dto;

public record LoginResponse(
        boolean passwordChangeRequired,
        CurrentUserView user
) {

    public static LoginResponse authenticated(CurrentUserView user, boolean passwordChangeRequired) {
        return new LoginResponse(passwordChangeRequired, user);
    }
}
