package com.approval.auth;

import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final SysUserMapper userMapper;

    public void onFailure(String username) {
        SysUser user = userMapper.findByUsername(username);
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

    public void onSuccess(Long userId) {
        userMapper.markLoginSuccess(userId);
    }
}
