package com.approval.audit;

import java.time.OffsetDateTime;

/** 审计日志查询视图。 */
public record AuditLogView(
        Long id,
        OffsetDateTime createdTime,
        String category,
        String eventType,
        String module,
        String action,
        Long actorId,
        String actorName,
        String targetType,
        String targetId,
        String result,
        Integer httpStatus,
        Integer durationMs,
        String ip,
        String userAgent,
        String requestMethod,
        String requestUri,
        String traceId,
        String errorCode,
        String errorMsg,
        String detail,
        String extra) {

    public static AuditLogView of(SysAuditLog log) {
        return new AuditLogView(
                log.getId(), log.getCreatedTime(), log.getCategory(), log.getEventType(),
                log.getModule(), log.getAction(), log.getActorId(), log.getActorName(),
                log.getTargetType(), log.getTargetId(), log.getResult(), log.getHttpStatus(),
                log.getDurationMs(), log.getIp(), log.getUserAgent(), log.getRequestMethod(), log.getRequestUri(),
                log.getTraceId(), log.getErrorCode(), log.getErrorMsg(), log.getDetail(), log.getExtra());
    }
}
