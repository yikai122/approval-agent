package com.approval.workflow.condition;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 条件表达式求值：纯函数，不做 IO、不抛业务异常。
 *
 * <p>求值口径（对齐 Frappe 的结构化条件语义）：
 * <ul>
 *   <li>字段缺失或为 {@code null} 时，除 {@code is_null} / {@code is_not_null} 外一律不命中；</li>
 *   <li>数值比较统一转 {@link BigDecimal}，避免整型与浮点混比；</li>
 *   <li>无法转换的运行时数据按"不命中"处理，不抛异常中断流程。</li>
 * </ul>
 */
public final class ConditionEvaluator {

    private ConditionEvaluator() {
    }

    public static boolean evaluate(ConditionExpression expression, Map<String, Object> context) {
        if (expression instanceof ConditionExpression.And and) {
            for (ConditionExpression child : and.children()) {
                if (!evaluate(child, context)) {
                    return false;
                }
            }
            return true;
        }
        if (expression instanceof ConditionExpression.Or or) {
            for (ConditionExpression child : or.children()) {
                if (evaluate(child, context)) {
                    return true;
                }
            }
            return false;
        }
        if (expression instanceof ConditionExpression.Not not) {
            return !evaluate(not.child(), context);
        }
        return evaluateComparison((ConditionExpression.Comparison) expression, context);
    }

    private static boolean evaluateComparison(ConditionExpression.Comparison comparison,
                                              Map<String, Object> context) {
        Object actual = context.get(comparison.field().code());
        String op = comparison.op();

        if ("is_null".equals(op)) {
            return actual == null;
        }
        if ("is_not_null".equals(op)) {
            return actual != null;
        }
        if (actual == null) {
            return false;
        }

        Object expected = comparison.value();
        return switch (op) {
            case "eq" -> literalEquals(actual, expected);
            case "ne" -> !literalEquals(actual, expected);
            case "gt" -> {
                Integer c = compareNumbers(actual, expected);
                yield c != null && c > 0;
            }
            case "gte" -> {
                Integer c = compareNumbers(actual, expected);
                yield c != null && c >= 0;
            }
            case "lt" -> {
                Integer c = compareNumbers(actual, expected);
                yield c != null && c < 0;
            }
            case "lte" -> {
                Integer c = compareNumbers(actual, expected);
                yield c != null && c <= 0;
            }
            case "between" -> {
                List<?> range = (List<?>) expected;
                Integer low = compareNumbers(actual, range.get(0));
                Integer high = compareNumbers(actual, range.get(1));
                yield low != null && high != null && low >= 0 && high <= 0;
            }
            case "in" -> ((List<?>) expected).stream().anyMatch(value -> literalEquals(actual, value));
            case "not_in" -> ((List<?>) expected).stream().noneMatch(value -> literalEquals(actual, value));
            default -> false;
        };
    }

    private static boolean literalEquals(Object actual, Object expected) {
        if (actual instanceof Number left && expected instanceof Number right) {
            BigDecimal a = toDecimal(left);
            BigDecimal b = toDecimal(right);
            return a != null && b != null && a.compareTo(b) == 0;
        }
        return actual.equals(expected);
    }

    private static Integer compareNumbers(Object left, Object right) {
        BigDecimal a = toDecimal(left);
        BigDecimal b = toDecimal(right);
        if (a == null || b == null) {
            return null;
        }
        return a.compareTo(b);
    }

    private static BigDecimal toDecimal(Object value) {
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        return null;
    }
}
