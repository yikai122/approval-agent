package com.approval.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作审计埋点。挂在 Controller 的写方法上，由 {@link AuditAspect} 统一记录成功与失败，
 * 业务代码不再手写 {@code auditService.record(...)}。
 *
 * <pre>
 * &#64;Audit(eventType = "USER_CREATED", module = "用户管理", action = "新增用户",
 *        targetType = "USER", targetId = "#result")
 * </pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Audit {

    /** 事件类型，例如 USER_CREATED、ORDER_APPROVED。 */
    String eventType();

    /** 审计类别：AUTH（认证）/ OPER（业务操作）。 */
    String category() default "OPER";

    /** 模块名，用于查询展示。 */
    String module() default "";

    /** 语义化动作名，用于查询展示。 */
    String action() default "";

    /** 目标对象类型，例如 USER、ORDER。 */
    String targetType() default "";

    /** 目标对象 id，支持 SpEL（{@code #result}、{@code #id}、{@code #body.orderNo()}）。 */
    String targetId() default "";

    /** 明细文案，支持 SpEL。 */
    String detail() default "";
}
