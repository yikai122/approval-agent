package com.approval.auth;

import com.approval.auth.dto.LoginLogView;
import com.approval.auth.entity.SysLoginLog;
import com.approval.auth.mapper.SysLoginLogMapper;
import com.approval.common.PageResult;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Consumer;

/**
 * 登录明细写入与查询。失败原因只写可读短语，不写密码、token。
 */
@Service
@RequiredArgsConstructor
public class LoginLogService {

    private static final int USER_AGENT_MAX = 512;
    private static final int MESSAGE_MAX = 255;
    private static final int EXPORT_PAGE_SIZE = 500;

    private final SysLoginLogMapper loginLogMapper;

    public void success(HttpServletRequest request, Long userId, String username) {
        record(request, userId, username, "SUCCESS", null);
    }

    public void failure(HttpServletRequest request, String username, String message) {
        record(request, null, username, "FAILURE", message);
    }

    public PageResult<LoginLogView> page(long pageNo, long pageSize, String username, String result,
                                         OffsetDateTime startTime, OffsetDateTime endTime) {
        IPage<SysLoginLog> page = loginLogMapper.selectPage(new Page<>(pageNo, pageSize),
                buildWrapper(username, result, startTime, endTime));
        List<LoginLogView> records = page.getRecords().stream()
                .map(this::toView)
                .toList();
        return new PageResult<>(records, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /** 导出用分页扫描，避免一次性把全表读进内存。 */
    public void forEach(String username, String result,
                        OffsetDateTime startTime, OffsetDateTime endTime,
                        Consumer<LoginLogView> consumer) {
        long pageNo = 1;
        while (true) {
            List<SysLoginLog> records = loginLogMapper.selectPage(
                            new Page<>(pageNo, EXPORT_PAGE_SIZE, false),
                            buildWrapper(username, result, startTime, endTime))
                    .getRecords();
            if (records.isEmpty()) {
                return;
            }
            records.forEach(log -> consumer.accept(toView(log)));
            if (records.size() < EXPORT_PAGE_SIZE) {
                return;
            }
            pageNo++;
        }
    }

    private LambdaQueryWrapper<SysLoginLog> buildWrapper(String username, String result,
                                                         OffsetDateTime startTime, OffsetDateTime endTime) {
        LambdaQueryWrapper<SysLoginLog> wrapper = Wrappers.lambdaQuery(SysLoginLog.class);
        if (StringUtils.hasText(username)) {
            wrapper.like(SysLoginLog::getUsername, username);
        }
        if (StringUtils.hasText(result)) {
            wrapper.eq(SysLoginLog::getResult, result);
        }
        wrapper.ge(startTime != null, SysLoginLog::getLoginTime, startTime)
                .le(endTime != null, SysLoginLog::getLoginTime, endTime);
        wrapper.orderByDesc(SysLoginLog::getLoginTime).orderByDesc(SysLoginLog::getId);
        return wrapper;
    }

    private LoginLogView toView(SysLoginLog log) {
        return new LoginLogView(log.getId(), log.getUsername(), log.getUserId(),
                log.getIp(), log.getUserAgent(), log.getResult(), log.getMessage(),
                log.getLoginTime());
    }

    private void record(HttpServletRequest request, Long userId, String username,
                        String result, String message) {
        if (!StringUtils.hasText(username)) {
            return;
        }
        SysLoginLog log = new SysLoginLog();
        log.setUserId(userId);
        log.setUsername(truncate(username.trim(), 64));
        log.setIp(request == null ? null : truncate(request.getRemoteAddr(), 64));
        log.setUserAgent(request == null ? null : truncate(request.getHeader("User-Agent"), USER_AGENT_MAX));
        log.setResult(result);
        log.setMessage(truncate(message, MESSAGE_MAX));
        log.setLoginTime(OffsetDateTime.now());
        loginLogMapper.insert(log);
    }

    private String truncate(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
