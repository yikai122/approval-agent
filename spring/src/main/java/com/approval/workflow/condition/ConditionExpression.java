package com.approval.workflow.condition;

import java.util.List;

/**
 * 条件表达式的内存表示（结构化 AST）。
 *
 * <p>只承载数据，不执行任何脚本或表达式字符串；求值由 {@link ConditionEvaluator} 按类型分派。
 */
public sealed interface ConditionExpression {

    /** 逻辑与：所有子节点为真才为真。 */
    record And(List<ConditionExpression> children) implements ConditionExpression {
    }

    /** 逻辑或：任一子节点为真即为真。 */
    record Or(List<ConditionExpression> children) implements ConditionExpression {
    }

    /** 逻辑非。 */
    record Not(ConditionExpression child) implements ConditionExpression {
    }

    /** 字段比较：{@code field op value}。 */
    record Comparison(ConditionField field, String op, Object value) implements ConditionExpression {
    }
}
