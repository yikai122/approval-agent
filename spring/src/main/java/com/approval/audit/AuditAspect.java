package com.approval.audit;

import com.approval.common.ApiResponse;
import com.approval.common.BusinessException;
import com.approval.security.LoginUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.util.Map;

/**
 * {@link Audit} 的切面实现：成功记 SUCCESS、异常记 FAILED 后原样重抛。
 * <p>
 * 切面挂在 Controller 层，此时业务事务（Service 上的 {@code @Transactional}）已提交或回滚，
 * 因此成功记录不会因为业务回滚而多出一条，失败记录也不会被业务回滚带走。
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class AuditAspect {

    private static final SpelExpressionParser PARSER = new SpelExpressionParser();

    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    @Around("@annotation(audit)")
    public Object around(ProceedingJoinPoint joinPoint, Audit audit) throws Throwable {
        long startedAt = System.currentTimeMillis();
        try {
            Object result = joinPoint.proceed();
            persist(joinPoint, audit, result, null, System.currentTimeMillis() - startedAt);
            return result;
        } catch (Throwable ex) {
            persist(joinPoint, audit, null, ex, System.currentTimeMillis() - startedAt);
            throw ex;
        } finally {
            AuditContext.clear();
        }
    }

    private void persist(ProceedingJoinPoint joinPoint, Audit audit, Object result, Throwable failure, long elapsed) {
        SysAuditLog entry = new SysAuditLog();
        entry.setCategory(audit.category());
        entry.setEventType(audit.eventType());
        entry.setModule(audit.module());
        entry.setAction(audit.action());
        entry.setTargetType(audit.targetType());
        entry.setTargetId(evaluate(joinPoint, audit.targetId(), result));
        entry.setDetail(evaluate(joinPoint, audit.detail(), result));
        entry.setResult(failure == null ? "SUCCESS" : "FAILED");
        entry.setDurationMs((int) Math.min(elapsed, Integer.MAX_VALUE));
        fillActor(entry);
        fillRequest(entry);

        if (failure == null) {
            entry.setHttpStatus(HttpStatus.OK.value());
        } else if (failure instanceof BusinessException business) {
            entry.setHttpStatus(business.getStatus().value());
            entry.setErrorCode(String.valueOf(business.getCode()));
            entry.setErrorMsg(business.getMessage());
        } else {
            entry.setHttpStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
            entry.setErrorCode("500");
            entry.setErrorMsg(failure.getClass().getSimpleName());
        }
        entry.setExtra(extraJson());

        auditService.write(entry);
    }

    private void fillActor(SysAuditLog entry) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof LoginUser user) {
            entry.setActorId(user.getId());
            entry.setActorName(user.getUsername());
        } else if (authentication != null) {
            entry.setActorName(authentication.getName());
        }
    }

    private void fillRequest(SysAuditLog entry) {
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return;
        }
        HttpServletRequest request = attributes.getRequest();
        AuditService.fillRequest(entry, request);
    }

    private String extraJson() {
        Map<String, Object> snapshot = AuditContext.snapshot();
        if (snapshot == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (Exception ex) {
            log.debug("审计 extra 序列化失败: {}", ex.getMessage());
            return null;
        }
    }

    private String evaluate(ProceedingJoinPoint joinPoint, String expression, Object result) {
        if (!StringUtils.hasText(expression)) {
            return null;
        }
        try {
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            String[] names = signature.getParameterNames();
            Object[] args = joinPoint.getArgs();

            StandardEvaluationContext context = new StandardEvaluationContext();
            if (names != null) {
                for (int i = 0; i < names.length && i < args.length; i++) {
                    context.setVariable(names[i], args[i]);
                }
            }
            context.setVariable("result", unwrap(result));
            context.setVariable("args", args);
            Object value = PARSER.parseExpression(expression).getValue(context);
            return value == null ? null : String.valueOf(value);
        } catch (Exception ex) {
            log.debug("审计 SpEL 求值失败: {} ({})", expression, ex.getMessage());
            return null;
        }
    }

    private static Object unwrap(Object result) {
        return result instanceof ApiResponse<?> response ? response.data() : result;
    }
}
