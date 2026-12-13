package com.approval.auth;

import com.approval.security.SessionKeys;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    /** 达到该失败次数后要求输入图形验证码。 */
    public static final int CAPTCHA_THRESHOLD = 2;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final SysUserMapper userMapper;

    /**
     * 是否需要验证码：本会话失败次数或账号累计失败次数任一达到阈值。
     * 前者覆盖“用户名不存在”的情况，后者覆盖攻击者不断换会话的情况。
     */
    public boolean isCaptchaRequired(String username, HttpSession session) {
        if (sessionFailures(session) >= CAPTCHA_THRESHOLD) {
            return true;
        }
        SysUser user = username == null ? null : userMapper.findByUsername(username);
        return user != null && Optional.ofNullable(user.getFailedAttempts()).orElse(0) >= CAPTCHA_THRESHOLD;
    }

    public void onFailure(String username, HttpSession session) {
        if (session != null) {
            session.setAttribute(SessionKeys.LOGIN_FAIL_COUNT, sessionFailures(session) + 1);
        }
        SysUser user = username == null ? null : userMapper.findByUsername(username);
        if (user == null) {
            return;
        }
        userMapper.incrementFailedAttempts(user.getId());
        SysUser fresh = userMapper.selectById(user.getId());
        if (fresh != null && fresh.getFailedAttempts() != null
                && fresh.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            userMapper.lockAccount(fresh.getId(), OffsetDateTime.now().plus(LOCK_DURATION));
            log.warn("账号连续登录失败达到上限，已锁定 15 分钟: {}", username);
        }
    }

    public void onSuccess(Long userId, HttpSession session, String ip) {
        if (session != null) {
            session.removeAttribute(SessionKeys.LOGIN_FAIL_COUNT);
        }
        userMapper.markLoginSuccess(userId, ip);
    }

    private int sessionFailures(HttpSession session) {
        if (session == null) {
            return 0;
        }
        Object value = session.getAttribute(SessionKeys.LOGIN_FAIL_COUNT);
        return value instanceof Integer count ? count : 0;
    }
}
