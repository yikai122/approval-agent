package com.approval.audit;

import com.approval.common.PageResult;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Consumer;

/** 审计日志只读查询。只允许过滤，不允许修改或删除。 */
@Service
@RequiredArgsConstructor
public class AuditQueryService {

    private static final int EXPORT_PAGE_SIZE = 500;

    private final SysAuditLogMapper auditLogMapper;

    public PageResult<AuditLogView> page(long pageNo, long pageSize, String category, String eventType,
                                         String module, String action, String actorName,
                                         String targetType, String targetId,
                                         String result, String traceId,
                                         OffsetDateTime startTime, OffsetDateTime endTime) {
        IPage<SysAuditLog> page = auditLogMapper.selectPage(new Page<>(pageNo, pageSize),
                buildWrapper(category, eventType, module, action, actorName, targetType, targetId,
                        result, traceId, startTime, endTime));
        return PageResult.of(page, AuditLogView::of);
    }

    /** 导出用分页扫描，避免一次性把全表读进内存。 */
    public void forEach(String category, String eventType, String module, String action, String actorName,
                        String targetType, String targetId, String result, String traceId,
                        OffsetDateTime startTime, OffsetDateTime endTime,
                        Consumer<SysAuditLog> consumer) {
        long pageNo = 1;
        while (true) {
            List<SysAuditLog> records = auditLogMapper.selectPage(
                            new Page<>(pageNo, EXPORT_PAGE_SIZE, false),
                            buildWrapper(category, eventType, module, action, actorName, targetType,
                                    targetId, result, traceId, startTime, endTime))
                    .getRecords();
            if (records.isEmpty()) {
                return;
            }
            records.forEach(consumer);
            if (records.size() < EXPORT_PAGE_SIZE) {
                return;
            }
            pageNo++;
        }
    }

    private LambdaQueryWrapper<SysAuditLog> buildWrapper(String category, String eventType,
                                                         String module, String action, String actorName,
                                                         String targetType, String targetId,
                                                         String result, String traceId,
                                                         OffsetDateTime startTime, OffsetDateTime endTime) {
        return Wrappers.lambdaQuery(SysAuditLog.class)
                .eq(StringUtils.hasText(category), SysAuditLog::getCategory, category)
                .like(StringUtils.hasText(eventType), SysAuditLog::getEventType, eventType)
                .like(StringUtils.hasText(module), SysAuditLog::getModule, module)
                .like(StringUtils.hasText(action), SysAuditLog::getAction, action)
                .like(StringUtils.hasText(actorName), SysAuditLog::getActorName, actorName)
                .eq(StringUtils.hasText(targetType), SysAuditLog::getTargetType, targetType)
                .eq(StringUtils.hasText(targetId), SysAuditLog::getTargetId, targetId)
                .eq(StringUtils.hasText(result), SysAuditLog::getResult, result)
                .eq(StringUtils.hasText(traceId), SysAuditLog::getTraceId, traceId)
                .ge(startTime != null, SysAuditLog::getCreatedTime, startTime)
                .le(endTime != null, SysAuditLog::getCreatedTime, endTime)
                .orderByDesc(SysAuditLog::getId);
    }
}
