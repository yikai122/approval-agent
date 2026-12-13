package com.approval.system.validation;

import com.approval.common.BusinessException;

import java.util.Locale;
import java.util.Set;

/**
 * 账号与密码校验规则。
 *
 * <p>规则口径复用成熟开源实现与标准，不自创：
 * <ul>
 *   <li>密码长度 12–128：OWASP ASVS 2.1.1（至少 12 位）、2.1.2（允许 64 位以上、超过 128 拒绝）。</li>
 *   <li>允许空格与 Unicode、不做字符类型强制：OWASP ASVS 2.1.3、2.1.4、2.1.9。</li>
 *   <li>不得包含用户名、不得是常见弱口令、不得全为同一字符：passay 的
 *       {@code UsernameRule}、{@code DictionaryRule}、{@code RepeatCharacterRegexRule}，
 *       对应 OWASP ASVS 2.1.7（对已泄露/常见口令做黑名单校验）。</li>
 *   <li>用户名长度 3–32、昵称不超过 32：对齐 RuoYi 的 {@code @Length(min=2,max=30)}
 *       与 {@code @Size(max=30)} 量级。</li>
 * </ul>
 *
 * <p>额外拒绝控制字符与 Unicode 替换符 U+FFFD：客户端编码错误时会产生这类字符，
 * 放任入库会得到看不见的乱码账号。
 */
public final class CredentialPolicy {

    public static final int USERNAME_MIN = 3;
    public static final int USERNAME_MAX = 32;
    public static final int PASSWORD_MIN = 12;
    public static final int PASSWORD_MAX = 128;
    public static final int NICKNAME_MAX = 32;

    /** 常见弱口令，对齐 OWASP ASVS 2.1.7 的本地黑名单做法（示例集，可扩充）。 */
    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "password", "password123", "password1234", "123456789012",
            "012345678901", "qwertyuiop12", "admin123456", "abc123456789",
            "111111111111", "000000000000", "iloveyou1234", "welcome12345");

    private CredentialPolicy() {
    }

    public static void validateUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new BusinessException("用户名不能为空");
        }
        String value = username.trim();
        if (value.length() < USERNAME_MIN || value.length() > USERNAME_MAX) {
            throw new BusinessException("用户名长度需在 " + USERNAME_MIN + "–" + USERNAME_MAX + " 位之间");
        }
        if (!value.matches("^[a-zA-Z0-9_.-]+$")) {
            throw new BusinessException("用户名只能包含字母、数字、下划线、点和中划线");
        }
        rejectUnsafeCharacters(value, "用户名");
    }

    public static void validatePassword(String password, String username) {
        if (password == null || password.isEmpty()) {
            throw new BusinessException("密码不能为空");
        }
        if (password.length() < PASSWORD_MIN || password.length() > PASSWORD_MAX) {
            throw new BusinessException("密码长度需在 " + PASSWORD_MIN + "–" + PASSWORD_MAX + " 位之间");
        }
        if (!password.equals(password.strip())) {
            throw new BusinessException("密码首尾不能包含空白字符");
        }
        rejectUnsafeCharacters(password, "密码");

        String lower = password.toLowerCase(Locale.ROOT);
        if (COMMON_PASSWORDS.contains(lower)) {
            throw new BusinessException("密码过于常见，请更换");
        }
        if (username != null && username.trim().length() >= USERNAME_MIN
                && lower.contains(username.trim().toLowerCase(Locale.ROOT))) {
            throw new BusinessException("密码不能包含用户名");
        }
        if (allSameCharacter(password)) {
            throw new BusinessException("密码不能全部为同一字符");
        }
    }

    /**
     * 昵称规范化：去首尾空白、拒绝控制字符与 U+FFFD，长度不超过 32。
     *
     * @return 规范化后的昵称；入参为空时返回 {@code null}
     */
    public static String normalizeNickname(String nickname) {
        if (nickname == null || nickname.isBlank()) {
            return null;
        }
        String value = nickname.strip();
        rejectUnsafeCharacters(value, "昵称");
        if (value.length() > NICKNAME_MAX) {
            throw new BusinessException("昵称不能超过 " + NICKNAME_MAX + " 个字符");
        }
        return value;
    }

    private static void rejectUnsafeCharacters(String value, String label) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '\uFFFD' || Character.isISOControl(ch)) {
                throw new BusinessException(label + "包含不可见字符或乱码，请重新输入");
            }
        }
    }

    private static boolean allSameCharacter(String value) {
        char first = value.charAt(0);
        for (int i = 1; i < value.length(); i++) {
            if (value.charAt(i) != first) {
                return false;
            }
        }
        return true;
    }
}
