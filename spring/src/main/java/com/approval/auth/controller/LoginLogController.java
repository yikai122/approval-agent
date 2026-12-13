package com.approval.auth.controller;

import com.approval.audit.AuditService;
import com.approval.auth.LoginLogService;
import com.approval.auth.dto.LoginLogView;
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

/**
 * 登录日志查询与导出；只读，日志本身由登录流程写入。
 */
@Slf4j
@RestController
@RequestMapping("/api/system/login-logs")
@RequiredArgsConstructor
public class LoginLogController {

    private final LoginLogService loginLogService;
    private final AuditService auditService;
    private final MeterRegistry meterRegistry;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('system:loginlog:list', 'system:auditlog:list')")
    public ApiResponse<PageResult<LoginLogView>> page(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String result,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime endTime,
            Authentication authentication) {
        meterRegistry.counter("approval.loginlog.query").increment();
        log.info("登录日志查询 actor={} username={} result={} start={} end={}",
                authentication == null ? "anonymous" : authentication.getName(),
                username, result, startTime, endTime);
        return ApiResponse.ok(loginLogService.page(Math.max(page, 1),
                Math.min(Math.max(size, 1), 100), username, result, startTime, endTime));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('system:loginlog:export')")
    public void export(@RequestParam(required = false) String username,
                       @RequestParam(required = false) String result,
                       @RequestParam(required = false)
                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime startTime,
                       @RequestParam(required = false)
                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime endTime,
                       HttpServletRequest request,
                       HttpServletResponse response,
                       Authentication authentication) throws IOException {
        String filename = "login-logs-" + OffsetDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")) + ".csv";
        PrintWriter writer = CsvExporter.begin(response, filename);
        CsvExporter.row(writer, "时间", "用户名", "用户ID", "结果", "原因", "IP", "UA");
        AtomicLong count = new AtomicLong();
        loginLogService.forEach(username, result, startTime, endTime, row -> {
            CsvExporter.row(writer, row.loginTime(), row.username(), row.userId(),
                    row.result(), row.message(), row.ip(), row.userAgent());
            count.incrementAndGet();
        });
        writer.flush();
        recordExport(authentication, request, count.get());
    }

    private void recordExport(Authentication authentication, HttpServletRequest request, long rows) {
        Long actorId = null;
        String actorName = null;
        if (authentication != null && authentication.getPrincipal() instanceof LoginUser user) {
            actorId = user.getId();
            actorName = user.getUsername();
        } else if (authentication != null) {
            actorName = authentication.getName();
        }
        auditService.record("EXPORT_LOGIN_LOG", "SUCCESS", actorId, actorName,
                "LOGIN_LOG", null, "rows=" + rows, request);
    }
}
