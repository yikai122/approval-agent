package com.approval.auth;

import com.approval.auth.dto.CaptchaView;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;

class CaptchaServiceTest {

    private final CaptchaService service = new CaptchaService();

    @Test
    void generateReturnsPngDataUri() {
        MockHttpSession session = new MockHttpSession();

        CaptchaView view = service.generate(session);

        assertThat(view.image()).startsWith("data:image/png;base64,");
        assertThat(view.image().length()).isGreaterThan(200);
        assertThat(view.expiresIn()).isEqualTo(120);
    }

    @Test
    void codeIsFourCharsFromSafeAlphabet() {
        String code = service.randomCode();

        assertThat(code).hasSize(4);
        assertThat(code).doesNotContain("0", "O", "1", "I", "l", "2", "Z");
    }

    @Test
    void verifyAcceptsCorrectCodeOnlyOnce() {
        MockHttpSession session = new MockHttpSession();
        service.generate(session);
        String code = (String) session.getAttribute("APPROVAL_CAPTCHA_CODE");

        assertThat(service.verify(session, code)).isTrue();
        // 一次性：同一个码不能再通过
        assertThat(service.verify(session, code)).isFalse();
    }

    @Test
    void verifyIsCaseInsensitiveAndTrims() {
        MockHttpSession session = new MockHttpSession();
        service.generate(session);
        String code = (String) session.getAttribute("APPROVAL_CAPTCHA_CODE");

        assertThat(service.verify(session, "  " + code.toLowerCase() + "  ")).isTrue();
    }

    @Test
    void wrongCodeIsRejected() {
        MockHttpSession session = new MockHttpSession();
        service.generate(session);

        assertThat(service.verify(session, "XXXX")).isFalse();
        // 失败也作废，避免反复试探
        assertThat(session.getAttribute("APPROVAL_CAPTCHA_CODE")).isNull();
    }

    @Test
    void expiredCodeIsRejected() {
        MockHttpSession session = new MockHttpSession();
        service.generate(session);
        String code = (String) session.getAttribute("APPROVAL_CAPTCHA_CODE");
        session.setAttribute("APPROVAL_CAPTCHA_EXPIRES_AT", System.currentTimeMillis() - 1);

        assertThat(service.verify(session, code)).isFalse();
    }

    @Test
    void missingSessionOrInputIsRejected() {
        assertThat(service.verify(null, "ABCD")).isFalse();

        MockHttpSession session = new MockHttpSession();
        service.generate(session);
        assertThat(service.verify(session, "  ")).isFalse();
    }
}
