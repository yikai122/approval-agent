package com.approval.workflow.condition;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 条件表达式解析与校验。
 *
 * <p>把 {@code workflow_transition.condition_expr} 的 JSON 解析为 {@link ConditionExpression}，
 * 并在解析期完成全部校验：未知键、未知字段、未知操作符、类型不匹配、深度与节点数上限。
 * 解析失败抛 {@link ConditionException}，用于在保存流程定义时拒绝非法配置。
 *
 * <p>本类不执行任何表达式字符串，只做树结构校验；求值见 {@link ConditionEvaluator}。
 */
public final class ConditionParser {

    /** 最大嵌套深度（根节点记为第 1 层）。 */
    public static final int MAX_DEPTH = 10;

    /** 单表达式最大节点数。 */
    public static final int MAX_NODES = 50;

    private static final Set<String> LOGIC_KEYS = Set.of("and", "or", "not");
    private static final Set<String> COMPARISON_KEYS = Set.of("field", "op", "value");
    private static final Set<String> OPERATORS = Set.of(
            "eq", "ne", "gt", "gte", "lt", "lte", "in", "not_in", "between", "is_null", "is_not_null");

    private ConditionParser() {
    }

    public static ConditionExpression parse(Object json) {
        return parseNode(json, 1, new int[]{0});
    }

    private static ConditionExpression parseNode(Object json, int depth, int[] nodes) {
        if (depth > MAX_DEPTH) {
            throw new ConditionException("条件表达式超过最大深度 " + MAX_DEPTH);
        }
        if (++nodes[0] > MAX_NODES) {
            throw new ConditionException("条件表达式超过最大节点数 " + MAX_NODES);
        }
        if (!(json instanceof Map<?, ?> map)) {
            throw new ConditionException("条件节点必须是 JSON 对象");
        }

        Set<String> keys = new LinkedHashSet<>();
        map.keySet().forEach(key -> keys.add(String.valueOf(key)));

        if (keys.contains("and") || keys.contains("or")) {
            String logic = keys.contains("and") ? "and" : "or";
            if (keys.size() != 1) {
                throw new ConditionException(logic + " 节点不能与其他键混用");
            }
            Object raw = map.get(logic);
            if (!(raw instanceof List<?> children) || children.isEmpty()) {
                throw new ConditionException(logic + " 必须是非空数组");
            }
            List<ConditionExpression> parsed = new ArrayList<>(children.size());
            for (Object child : children) {
                parsed.add(parseNode(child, depth + 1, nodes));
            }
            return "and".equals(logic)
                    ? new ConditionExpression.And(parsed)
                    : new ConditionExpression.Or(parsed);
        }

        if (keys.contains("not")) {
            if (keys.size() != 1) {
                throw new ConditionException("not 节点不能与其他键混用");
            }
            return new ConditionExpression.Not(parseNode(map.get("not"), depth + 1, nodes));
        }

        return parseComparison(map, keys);
    }

    private static ConditionExpression parseComparison(Map<?, ?> map, Set<String> keys) {
        for (String key : keys) {
            if (!COMPARISON_KEYS.contains(key)) {
                throw new ConditionException("条件节点包含未知键: " + key);
            }
        }

        Object fieldRaw = map.get("field");
        Object opRaw = map.get("op");
        if (!(fieldRaw instanceof String fieldCode)) {
            throw new ConditionException("条件节点缺少 field");
        }
        if (!(opRaw instanceof String op)) {
            throw new ConditionException("条件节点缺少 op");
        }

        ConditionField field = ConditionField.of(fieldCode)
                .orElseThrow(() -> new ConditionException("未知条件字段: " + fieldCode));
        if (!OPERATORS.contains(op)) {
            throw new ConditionException("未知条件操作符: " + op);
        }
        if (!field.allowedOperators().contains(op)) {
            throw new ConditionException("字段 " + fieldCode + " 不支持操作符 " + op);
        }

        Object value = map.get("value");
        validateValue(field, op, value);
        return new ConditionExpression.Comparison(field, op, value);
    }

    private static void validateValue(ConditionField field, String op, Object value) {
        if ("is_null".equals(op) || "is_not_null".equals(op)) {
            return;
        }
        if (value == null) {
            throw new ConditionException("操作符 " + op + " 需要 value");
        }
        switch (op) {
            case "eq", "ne" -> {
                if (!field.acceptsLiteral(value)) {
                    throw new ConditionException("字段 " + field.code() + " 的 " + op + " 值类型不匹配");
                }
            }
            case "gt", "gte", "lt", "lte" -> {
                if (!(value instanceof Number)) {
                    throw new ConditionException("字段 " + field.code() + " 的 " + op + " 需要数值");
                }
            }
            case "in", "not_in" -> {
                if (!(value instanceof List<?> list) || list.isEmpty()) {
                    throw new ConditionException(op + " 需要非空数组");
                }
                if (!field.acceptsLiterals(list)) {
                    throw new ConditionException("字段 " + field.code() + " 的 " + op + " 成员类型不匹配");
                }
            }
            case "between" -> {
                if (!(value instanceof List<?> list)) {
                    throw new ConditionException("between 需要两元素数组");
                }
                if (!field.acceptsRange(list)) {
                    throw new ConditionException("字段 " + field.code() + " 的 between 需要两个数值");
                }
            }
            default -> throw new ConditionException("未知条件操作符: " + op);
        }
    }
}
