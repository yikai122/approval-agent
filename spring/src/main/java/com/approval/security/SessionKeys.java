package com.approval.security;

/**
 * Session 中使用的固定 key，避免各处硬编码字符串。
 */
public final class SessionKeys {

    /** 会话签发时间，用于绝对时长上限判断。 */
    public static final String LOGIN_AT = "APPROVAL_LOGIN_AT";

    /** 图形验证码答案与过期时间。 */
    public static final String CAPTCHA_CODE = "APPROVAL_CAPTCHA_CODE";
    public static final String CAPTCHA_EXPIRES_AT = "APPROVAL_CAPTCHA_EXPIRES_AT";

    /** 当前会话内的登录失败次数，用于决定何时要求验证码。 */
    public static final String LOGIN_FAIL_COUNT = "APPROVAL_LOGIN_FAIL_COUNT";

    /** 管理员重置密码后，会话只能访问改密与登出接口。 */
    public static final String PASSWORD_CHANGE_REQUIRED = "APPROVAL_PASSWORD_CHANGE_REQUIRED";

    private SessionKeys() {
    }
}
