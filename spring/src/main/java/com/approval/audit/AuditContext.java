package com.approval.audit;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 当前请求内的审计上下文：业务方法把变更前后的关键字段放进来，
 * 由 {@link AuditAspect} 统一序列化进 {@code extra} 列。
 */
public final class AuditContext {

    private static final ThreadLocal<Map<String, Object>> HOLDER = new ThreadLocal<>();

    private AuditContext() {
    }

    public static void put(String key, Object value) {
        Map<String, Object> context = HOLDER.get();
        if (context == null) {
            context = new LinkedHashMap<>();
            HOLDER.set(context);
        }
        context.put(key, value);
    }

    public static Map<String, Object> snapshot() {
        Map<String, Object> context = HOLDER.get();
        return context == null || context.isEmpty() ? null : new LinkedHashMap<>(context);
    }

    public static void clear() {
        HOLDER.remove();
    }
}
