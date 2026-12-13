package com.approval.audit;

import jakarta.servlet.http.HttpServletRequest;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 审计写入。认证事件（登录/会话）在这里按事件类型归入 AUTH 类别；
 * 业务操作由 {@link AuditAspect} 通过 {@link #write(SysAuditLog)} 写入。
 * <p>
 * 审计失败永不抛出：写入异常只记 WARN，不能拖垮主流程。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final int MAX_IP = 64;
    private static final int MAX_UA = 256;
    private static final int MAX_DETAIL = 2000;
    private static final int MAX_EXTRA = 8000;

    private final SysAuditLogMapper auditLogMapper;
    private final MeterRegistry meterRegistry;

    public void record(String eventType, String result, Long actorId, String actorName,
                       String targetType, String targetId, HttpServletRequest request) {
        record(eventType, result, actorId, actorName, targetType, targetId, null, request);
    }

    public void record(String eventType, String result, Long actorId, String actorName,
                       String targetType, String targetId, String detail, HttpServletRequest request) {
        SysAuditLog entry = new SysAuditLog();
        entry.setCategory(categoryOf(eventType));
        entry.setEventType(eventType);
        entry.setResult(result);
        entry.setActorId(actorId);
        entry.setActorName(actorName);
        entry.setTargetType(targetType);
        entry.setTargetId(targetId);
        entry.setDetail(detail);
        fillRequest(entry, request);
        write(entry);
    }

    /** 由切面构造好的完整记录，统一截断后落库。 */
    public void write(SysAuditLog entry) {
        try {
            entry.setActorName(truncate(entry.getActorName(), 64));
            entry.setTargetType(truncate(entry.getTargetType(), 64));
            entry.setTargetId(truncate(entry.getTargetId(), 64));
            entry.setDetail(truncate(entry.getDetail(), MAX_DETAIL));
            entry.setExtra(truncateJson(entry.getExtra(), MAX_EXTRA));
            entry.setErrorMsg(truncate(entry.getErrorMsg(), 512));
            entry.setErrorCode(truncate(entry.getErrorCode(), 32));
            entry.setRequestUri(truncate(entry.getRequestUri(), 255));
            entry.setRequestMethod(truncate(entry.getRequestMethod(), 8));
            entry.setIp(truncate(entry.getIp(), MAX_IP));
            entry.setUserAgent(truncate(entry.getUserAgent(), MAX_UA));
            entry.setTraceId(truncate(entry.getTraceId(), 64));
            auditLogMapper.insert(entry);
        } catch (Exception ex) {
            // 审计失败不能影响主流程；计数用于暴露“审计静默丢失”
            meterRegistry.counter("approval.audit.write.failure").increment();
            log.warn("写入审计日志失败: {}", ex.getMessage());
        }
    }

    /** 从请求补齐来源信息；切面与认证事件共用。 */
    public static void fillRequest(SysAuditLog entry, HttpServletRequest request) {
        if (request == null) {
            return;
        }
        entry.setIp(request.getRemoteAddr());
        entry.setUserAgent(request.getHeader("User-Agent"));
        entry.setRequestMethod(request.getMethod());
        entry.setRequestUri(request.getRequestURI());
        if (!StringUtils.hasText(entry.getTraceId())) {
            entry.setTraceId(MDC.get(TraceIdFilter.TRACE_ID));
        }
    }

    static String categoryOf(String eventType) {
        if (eventType == null) {
            return "OPER";
        }
        return eventType.startsWith("LOGIN") || eventType.startsWith("LOGOUT")
                || eventType.startsWith("SESSION") || eventType.startsWith("PASSWORD_")
                ? "AUTH" : "OPER";
    }

    private static String truncate(String value, int max) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    /** extra 是 jsonb，按字符硬截会变成非法 JSON；超限时退化为合法摘要，保住整条审计。 */
    static String truncateJson(String value, int max) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        if (value.length() <= max) {
            return value;
        }
        return "{\"truncated\":true,\"originalLength\":" + value.length() + "}";
    }
}
