package com.approval.auth;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;

import static org.assertj.core.api.Assertions.assertThat;

/** 登录失败原因：只区分可安全展示的状态，不泄露账号是否存在。 */
class AuthControllerFailureReasonTest {

    @Test
    void mapsLockedAndDisabled() {
        assertThat(AuthController.loginFailureReason(new LockedException("locked"))).isEqualTo("账号已锁定");
        assertThat(AuthController.loginFailureReason(new DisabledException("disabled"))).isEqualTo("账号已停用");
    }

    @Test
    void keepsGenericMessageForBadCredentials() {
        assertThat(AuthController.loginFailureReason(new BadCredentialsException("bad")))
                .isEqualTo("密码错误或账号不可用");
        assertThat(AuthController.loginFailureReason(new AuthenticationServiceException("x")))
                .isEqualTo("密码错误或账号不可用");
    }
}
