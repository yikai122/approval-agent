package com.approval.workflow.condition;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 条件表达式 DSL：解析、校验与求值。
 *
 * <p>行为口径参考 Frappe Workflow 的结构化条件：字段必须存在、字段为空不命中、
 * 同优先级歧义在保存时拒绝。我们不使用字符串表达式与 eval。
 */
class ConditionExpressionTest {

    private static Map<String, Object> cmp(String field, String op, Object value) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("field", field);
        node.put("op", op);
        if (value != null) {
            node.put("value", value);
        }
        return node;
    }

    private static Map<String, Object> ctx(Object... kv) {
        Map<String, Object> context = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            context.put((String) kv[i], kv[i + 1]);
        }
        return context;
    }

    private static boolean eval(Map<String, Object> json, Map<String, Object> context) {
        return ConditionEvaluator.evaluate(ConditionParser.parse(json), context);
    }

    @Test
    void andRequiresEveryChild() {
        Map<String, Object> json = Map.of("and", List.of(
                cmp("order_type", "eq", "PURCHASE"),
                cmp("total_amount", "gt", 5000)));

        assertThat(eval(json, ctx("order_type", "PURCHASE", "total_amount", 6000))).isTrue();
        assertThat(eval(json, ctx("order_type", "PURCHASE", "total_amount", 4000))).isFalse();
    }

    @Test
    void missingFieldDoesNotMatchZero() {
        Map<String, Object> json = cmp("total_amount", "eq", 0);

        assertThat(eval(json, new HashMap<>())).as("字段缺失不能当成 0 命中").isFalse();
    }

    @Test
    void isNullMatchesMissingField() {
        assertThat(eval(cmp("total_amount", "is_null", null), new HashMap<>())).isTrue();
        assertThat(eval(cmp("total_amount", "is_not_null", null), new HashMap<>())).isFalse();
    }

    @Test
    void betweenIsInclusive() {
        Map<String, Object> json = cmp("total_amount", "between", List.of(100, 500));

        assertThat(eval(json, ctx("total_amount", 100))).isTrue();
        assertThat(eval(json, ctx("total_amount", 500))).isTrue();
        assertThat(eval(json, ctx("total_amount", 501))).isFalse();
    }

    @Test
    void inListMatchesAnyMember() {
        Map<String, Object> json = cmp("order_type", "in",
                List.of("PURCHASE", "EXPENSE_REIMBURSEMENT"));

        assertThat(eval(json, ctx("order_type", "PURCHASE"))).isTrue();
        assertThat(eval(json, ctx("order_type", "OTHER"))).isFalse();
    }

    @Test
    void notInvertsChild() {
        Map<String, Object> json = Map.of("not", cmp("has_invoice", "eq", true));

        assertThat(eval(json, ctx("has_invoice", false))).isTrue();
        assertThat(eval(json, ctx("has_invoice", true))).isFalse();
    }

    @Test
    void unknownFieldIsRejected() {
        assertThatThrownBy(() -> ConditionParser.parse(cmp("unknown_field", "eq", 1)))
                .isInstanceOf(ConditionException.class)
                .hasMessageContaining("unknown_field");
    }

    @Test
    void unknownOperatorIsRejected() {
        assertThatThrownBy(() -> ConditionParser.parse(cmp("total_amount", "foo", 1)))
                .isInstanceOf(ConditionException.class)
                .hasMessageContaining("foo");
    }

    @Test
    void unknownKeyIsRejected() {
        Map<String, Object> json = new LinkedHashMap<>(cmp("total_amount", "gt", 1));
        json.put("extra", 1);

        assertThatThrownBy(() -> ConditionParser.parse(json))
                .isInstanceOf(ConditionException.class);
    }

    @Test
    void depthLimitIsEnforced() {
        Object json = cmp("total_amount", "gt", 1);
        for (int i = 0; i < 11; i++) {
            json = Map.of("not", json);
        }
        Object nested = json;

        assertThatThrownBy(() -> ConditionParser.parse(nested))
                .isInstanceOf(ConditionException.class)
                .hasMessageContaining("深度");
    }

    @Test
    void nodeLimitIsEnforced() {
        List<Map<String, Object>> children = new java.util.ArrayList<>();
        for (int i = 0; i < 51; i++) {
            children.add(cmp("total_amount", "gt", i));
        }
        Map<String, Object> json = Map.of("and", children);

        assertThatThrownBy(() -> ConditionParser.parse(json))
                .isInstanceOf(ConditionException.class)
                .hasMessageContaining("节点");
    }

    @Test
    void typeMismatchIsRejected() {
        assertThatThrownBy(() -> ConditionParser.parse(cmp("order_type", "gt", 1)))
                .isInstanceOf(ConditionException.class);

        assertThatThrownBy(() -> ConditionParser.parse(cmp("total_amount", "eq", "abc")))
                .isInstanceOf(ConditionException.class);
    }

    @Test
    void emptyAndIsRejected() {
        assertThatThrownBy(() -> ConditionParser.parse(Map.of("and", List.of())))
                .isInstanceOf(ConditionException.class);
    }
}
