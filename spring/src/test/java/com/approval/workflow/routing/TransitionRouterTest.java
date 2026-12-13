package com.approval.workflow.routing;

import com.approval.workflow.condition.ConditionException;
import com.approval.workflow.entity.WorkflowTransition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 流转路由：按优先级选第一条命中的流转。
 *
 * <p>条件是结构化 JSON DSL，求值不执行字符串表达式。
 */
class TransitionRouterTest {

    private static WorkflowTransition transition(long id, String type, String expr, int priority) {
        WorkflowTransition transition = new WorkflowTransition();
        transition.setId(id);
        transition.setFromNodeId(1L);
        transition.setToNodeId(id);
        transition.setConditionType(type);
        transition.setConditionExpr(expr);
        transition.setPriority(priority);
        return transition;
    }

    @Test
    void alwaysMatchesWithoutExpression() {
        var selected = TransitionRouter.select(
                List.of(transition(2, "ALWAYS", null, 0)), Map.of());

        assertThat(selected.map(WorkflowTransition::getToNodeId)).contains(2L);
    }

    @Test
    void picksFirstMatchByPriority() {
        var small = transition(10, "AMOUNT_BRANCH",
                "{\"field\":\"total_amount\",\"op\":\"lte\",\"value\":5000}", 0);
        var large = transition(20, "AMOUNT_BRANCH",
                "{\"field\":\"total_amount\",\"op\":\"gt\",\"value\":5000}", 1);
        var fallback = transition(30, "ALWAYS", null, 2);
        var transitions = List.of(small, large, fallback);

        assertThat(TransitionRouter.select(transitions, Map.of("total_amount", 6000))
                .map(WorkflowTransition::getToNodeId)).contains(20L);
        assertThat(TransitionRouter.select(transitions, Map.of("total_amount", 1000))
                .map(WorkflowTransition::getToNodeId)).contains(10L);
    }

    @Test
    void missingAmountFallsBackToAlways() {
        var large = transition(20, "AMOUNT_BRANCH",
                "{\"field\":\"total_amount\",\"op\":\"gt\",\"value\":5000}", 0);
        var fallback = transition(30, "ALWAYS", null, 1);

        assertThat(TransitionRouter.select(List.of(large, fallback), Map.of())
                .map(WorkflowTransition::getToNodeId)).contains(30L);
    }

    @Test
    void returnsEmptyWhenNothingMatches() {
        var large = transition(20, "AMOUNT_BRANCH",
                "{\"field\":\"total_amount\",\"op\":\"gt\",\"value\":5000}", 0);

        assertThat(TransitionRouter.select(List.of(large), Map.of("total_amount", 100))).isEmpty();
    }

    @Test
    void invalidExpressionIsRejected() {
        var broken = transition(40, "AMOUNT_BRANCH", "{not json", 0);

        assertThatThrownBy(() -> TransitionRouter.select(List.of(broken), Map.of("total_amount", 1)))
                .isInstanceOf(ConditionException.class);
    }
}
