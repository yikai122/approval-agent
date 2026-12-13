package com.approval.system.validation;

import com.approval.common.BusinessException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 账号与密码规则：对齐 OWASP ASVS 2.1 与 passay 的规则口径。
 */
class CredentialPolicyTest {

    @Test
    void validPasswordPasses() {
        assertThatCode(() -> CredentialPolicy.validatePassword("Q7m#vL2pX9sT", "proc_user"))
                .doesNotThrowAnyException();
    }

    @Test
    void shortPasswordIsRejected() {
        assertThatThrownBy(() -> CredentialPolicy.validatePassword("Short@1234", "proc_user"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("12");
    }

    @Test
    void overlongPasswordIsRejected() {
        String tooLong = "A1" + "b".repeat(127);

        assertThatThrownBy(() -> CredentialPolicy.validatePassword(tooLong, "proc_user"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("128");
    }

    @Test
    void passwordContainingUsernameIsRejected() {
        assertThatThrownBy(() -> CredentialPolicy.validatePassword("xx_proc_user_xx", "proc_user"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户名");
    }

    @Test
    void commonPasswordIsRejected() {
        assertThatThrownBy(() -> CredentialPolicy.validatePassword("password1234", "proc_user"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("常见");
    }

    @Test
    void repeatedCharacterPasswordIsRejected() {
        assertThatThrownBy(() -> CredentialPolicy.validatePassword("aaaaaaaaaaaa", "proc_user"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("同一字符");
    }

    @Test
    void leadingTrailingWhitespaceIsRejected() {
        assertThatThrownBy(() -> CredentialPolicy.validatePassword(" Q7m#vL2pX9sT", "proc_user"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("空白");
    }

    @Test
    void internalSpacesAreAllowed() {
        // ASVS 2.1.3：允许密码包含空格
        assertThatCode(() -> CredentialPolicy.validatePassword("Q7m vL2 pX9sT", "proc_user"))
                .doesNotThrowAnyException();
    }

    @Test
    void unicodePasswordIsAllowed() {
        // ASVS 2.1.4：允许 Unicode
        assertThatCode(() -> CredentialPolicy.validatePassword("密码密码密码密码密码密码", "proc_user"))
                .doesNotThrowAnyException();
    }

    @Test
    void usernameRulesAreEnforced() {
        assertThatThrownBy(() -> CredentialPolicy.validateUsername("ab"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> CredentialPolicy.validateUsername("bad name"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> CredentialPolicy.validateUsername("a".repeat(33)))
                .isInstanceOf(BusinessException.class);
        assertThatCode(() -> CredentialPolicy.validateUsername("proc_user.1")).doesNotThrowAnyException();
    }

    @Test
    void nicknameRejectsReplacementCharacter() {
        // 客户端编码错误会落成 U+FFFD，必须拒绝
        assertThatThrownBy(() -> CredentialPolicy.normalizeNickname("财务\uFFFD"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("乱码");
    }

    @Test
    void nicknameRejectsControlCharacters() {
        assertThatThrownBy(() -> CredentialPolicy.normalizeNickname("财\u0001务"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可见字符");
    }

    @Test
    void nicknameIsTrimmedAndAllowed() {
        assertThat(CredentialPolicy.normalizeNickname("  财务  ")).isEqualTo("财务");
        assertThat(CredentialPolicy.normalizeNickname("  ")).isNull();
        assertThatThrownBy(() -> CredentialPolicy.normalizeNickname("称".repeat(33)))
                .isInstanceOf(BusinessException.class);
    }
}
