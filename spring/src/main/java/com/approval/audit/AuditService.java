package com.approval.audit;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final int MAX_IP = 64;
    private static final int MAX_UA = 256;
    private static final int MAX_DETAIL = 2000;

    private final SysAuditLogMapper auditLogMapper;

    public void record(String eventType, String result, Long actorId, String actorName,
                       String targetType, String targetId, HttpServletRequest request) {
        record(eventType, result, actorId, actorName, targetType, targetId, null, request);
    }

    public void record(String eventType, String result, Long actorId, String actorName,
                       String targetType, String targetId, String detail, HttpServletRequest request) {
        try {
            SysAuditLog entry = new SysAuditLog();
            entry.setEventType(eventType);
            entry.setResult(result);
            entry.setActorId(actorId);
            entry.setActorName(truncate(actorName, 64));
            entry.setTargetType(truncate(targetType, 64));
            entry.setTargetId(truncate(targetId, 64));
            entry.setDetail(truncate(detail, MAX_DETAIL));
            if (request != null) {
                entry.setIp(truncate(request.getRemoteAddr(), MAX_IP));
                entry.setUserAgent(truncate(request.getHeader("User-Agent"), MAX_UA));
            }
            auditLogMapper.insert(entry);
        } catch (Exception ex) {
            // 审计失败不能影响主流程
            log.warn("写入审计日志失败: {}", ex.getMessage());
        }
    }

    private String truncate(String value, int max) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
