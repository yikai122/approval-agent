package com.approval.workflow.routing;

import com.approval.workflow.condition.ConditionEvaluator;
import com.approval.workflow.condition.ConditionException;
import com.approval.workflow.condition.ConditionParser;
import com.approval.workflow.entity.WorkflowTransition;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 流转路由：按优先级返回第一条命中的流转。
 *
 * <p>条件以结构化 JSON DSL 存储，求值走 {@link ConditionParser} 与 {@link ConditionEvaluator}，
 * 不解析也不执行字符串表达式。命中不了返回空，由调用方决定阻断。
 */
public final class TransitionRouter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TransitionRouter() {
    }

    public static Optional<WorkflowTransition> select(List<WorkflowTransition> transitions,
                                                      Map<String, Object> context) {
        for (WorkflowTransition transition : transitions) {
            if (matches(transition, context)) {
                return Optional.of(transition);
            }
        }
        return Optional.empty();
    }

    private static boolean matches(WorkflowTransition transition, Map<String, Object> context) {
        String type = transition.getConditionType();
        if (type == null || type.isBlank() || "ALWAYS".equals(type)) {
            return true;
        }
        String expression = transition.getConditionExpr();
        if (expression == null || expression.isBlank()) {
            return true;
        }
        Object json;
        try {
            json = MAPPER.readValue(expression, Object.class);
        } catch (Exception e) {
            throw new ConditionException("流转条件不是合法 JSON：" + transition.getId());
        }
        return ConditionEvaluator.evaluate(ConditionParser.parse(json), context);
    }
}
