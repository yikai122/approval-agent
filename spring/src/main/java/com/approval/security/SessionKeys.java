package com.approval.security;

/**
 * Session 中使用的固定 key，避免各处硬编码字符串。
 */
public final class SessionKeys {

    /** 会话签发时间，用于绝对时长上限判断。 */
    public static final String LOGIN_AT = "APPROVAL_LOGIN_AT";

    /** MFA 待验证状态。 */
    public static final String MFA_PENDING_USER_ID = "APPROVAL_MFA_USER_ID";
    public static final String MFA_PENDING_EXPIRES_AT = "APPROVAL_MFA_EXPIRES_AT";
    public static final String MFA_PENDING_ATTEMPTS = "APPROVAL_MFA_ATTEMPTS";

    /** 绑定阶段的临时密钥（未落库）。 */
    public static final String MFA_SETUP_SECRET = "APPROVAL_MFA_SETUP_SECRET";

    private SessionKeys() {
    }
}
