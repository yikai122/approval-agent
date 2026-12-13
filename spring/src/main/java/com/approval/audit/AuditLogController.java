package com.approval.audit;

import com.approval.common.ApiResponse;
import com.approval.common.CsvExporter;
import com.approval.common.PageResult;
import com.approval.security.LoginUser;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.PrintWriter;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicLong;

/** 审计日志查询接口，仅 system:auditlog:list 权限可访问。 */
@Slf4j
@RestController
@RequestMapping("/api/audit")
@RequiredArgsConstructor
public class AuditLogController {

    private final AuditQueryService auditQueryService;
    private final AuditService auditService;
    private final MeterRegistry meterRegistry;

    @GetMapping("/logs")
    @PreAuthorize("hasAuthority('system:auditlog:list')")
    public ApiResponse<PageResult<AuditLogView>> page(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actorName,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String traceId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime endTime,
            Authentication authentication) {
        long safeSize = Math.min(Math.max(size, 1), 100);
        long safePage = Math.max(page, 1);
        meterRegistry.counter("approval.audit.query").increment();
        log.info("审计日志查询 actor={} category={} eventType={} module={} action={} target={}/{} result={} traceId={} start={} end={}",
                authentication == null ? "anonymous" : authentication.getName(),
                category, eventType, module, action, targetType, targetId, result, traceId, startTime, endTime);
        return ApiResponse.ok(auditQueryService.page(safePage, safeSize, category, eventType,
                module, action, actorName, targetType, targetId, result, traceId, startTime, endTime));
    }

    @GetMapping("/logs/export")
    @PreAuthorize("hasAuthority('system:auditlog:export')")
    public void export(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actorName,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String traceId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime endTime,
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws IOException {
        String filename = "audit-logs-" + OffsetDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")) + ".csv";
        PrintWriter writer = CsvExporter.begin(response, filename);
        CsvExporter.row(writer, "时间", "类别", "事件", "模块", "动作", "操作人", "目标类型", "目标ID",
                "结果", "HTTP状态", "耗时(ms)", "IP", "UA", "方法", "URI", "traceId",
                "错误码", "错误信息", "明细");
        AtomicLong count = new AtomicLong();
        auditQueryService.forEach(category, eventType, module, action, actorName, targetType,
                targetId, result, traceId, startTime, endTime, row -> {
                    CsvExporter.row(writer, row.getCreatedTime(), row.getCategory(), row.getEventType(),
                            row.getModule(), row.getAction(), row.getActorName(), row.getTargetType(),
                            row.getTargetId(), row.getResult(), row.getHttpStatus(), row.getDurationMs(),
                            row.getIp(), row.getUserAgent(), row.getRequestMethod(), row.getRequestUri(),
                            row.getTraceId(), row.getErrorCode(), row.getErrorMsg(), row.getDetail());
                    count.incrementAndGet();
                });
        writer.flush();
        recordExport(authentication, request, "AUDIT", count.get());
    }

    private void recordExport(Authentication authentication, HttpServletRequest request,
                              String target, long rows) {
        Long actorId = null;
        String actorName = null;
        if (authentication != null && authentication.getPrincipal() instanceof LoginUser user) {
            actorId = user.getId();
            actorName = user.getUsername();
        } else if (authentication != null) {
            actorName = authentication.getName();
        }
        auditService.record("AUDIT_EXPORTED", "SUCCESS", actorId, actorName,
                target, null, "rows=" + rows, request);
    }
}
