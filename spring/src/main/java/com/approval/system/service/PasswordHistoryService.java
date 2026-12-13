package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.system.entity.SysPasswordHistory;
import com.approval.system.mapper.SysPasswordHistoryMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 密码历史：最近 5 次使用过的密码不可复用。
 *
 * <p>只追加旧密码的 BCrypt 哈希，不保存明文；超出的历史由本服务清理。
 */
@Service
@RequiredArgsConstructor
public class PasswordHistoryService {

    static final int HISTORY_LIMIT = 5;

    private final SysPasswordHistoryMapper historyMapper;
    private final PasswordEncoder passwordEncoder;

    public void ensureNotReused(Long userId, String rawPassword) {
        for (String hash : historyMapper.findRecentHashes(userId, HISTORY_LIMIT)) {
            if (passwordEncoder.matches(rawPassword, hash)) {
                throw new BusinessException("新密码不能与最近 " + HISTORY_LIMIT + " 次使用过的密码相同");
            }
        }
    }

    public void record(Long userId, String passwordHash) {
        if (passwordHash == null || passwordHash.isBlank()) {
            return;
        }
        SysPasswordHistory history = new SysPasswordHistory();
        history.setUserId(userId);
        history.setPasswordHash(passwordHash);
        history.setCreatedTime(OffsetDateTime.now());
        historyMapper.insert(history);
        prune(userId);
    }

    private void prune(Long userId) {
        List<Long> keep = historyMapper.selectList(Wrappers.lambdaQuery(SysPasswordHistory.class)
                        .eq(SysPasswordHistory::getUserId, userId)
                        .orderByDesc(SysPasswordHistory::getCreatedTime)
                        .orderByDesc(SysPasswordHistory::getId)
                        .last("limit " + HISTORY_LIMIT))
                .stream()
                .map(SysPasswordHistory::getId)
                .toList();
        if (keep.isEmpty()) {
            return;
        }
        historyMapper.delete(Wrappers.lambdaQuery(SysPasswordHistory.class)
                .eq(SysPasswordHistory::getUserId, userId)
                .notIn(SysPasswordHistory::getId, keep));
    }
}
