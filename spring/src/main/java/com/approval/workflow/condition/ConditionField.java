package com.approval.workflow.condition;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 条件表达式可引用的字段白名单及其类型。
 *
 * <p>只允许从审批单据与运行上下文中取这些字段；未登记的字段一律拒绝，避免条件读取任意数据。
 */
public enum ConditionField {

    ORDER_TYPE("order_type", Type.STRING),
    TOTAL_AMOUNT("total_amount", Type.NUMBER),
    CURRENCY("currency", Type.STRING),
    APPLICANT_ID("applicant_id", Type.NUMBER),
    DEPT_ID("dept_id", Type.NUMBER),
    ITEM_COUNT("item_count", Type.NUMBER),
    HAS_INVOICE("has_invoice", Type.BOOLEAN);

    public enum Type {
        STRING, NUMBER, BOOLEAN
    }

    private final String code;
    private final Type type;

    ConditionField(String code, Type type) {
        this.code = code;
        this.type = type;
    }

    public String code() {
        return code;
    }

    public Type type() {
        return type;
    }

    public static Optional<ConditionField> of(String code) {
        return Arrays.stream(values()).filter(field -> field.code.equals(code)).findFirst();
    }

    /**
     * 该字段允许使用的操作符。
     */
    public Set<String> allowedOperators() {
        return switch (type) {
            case STRING -> Set.of("eq", "ne", "in", "not_in", "is_null", "is_not_null");
            case NUMBER -> Set.of("eq", "ne", "gt", "gte", "lt", "lte",
                    "in", "not_in", "between", "is_null", "is_not_null");
            case BOOLEAN -> Set.of("eq", "ne", "is_null", "is_not_null");
        };
    }

    /**
     * 判断字面量是否与字段类型匹配。集合类操作符由调用方负责逐项校验。
     */
    public boolean acceptsLiteral(Object value) {
        return switch (type) {
            case STRING -> value instanceof String;
            case NUMBER -> value instanceof Number;
            case BOOLEAN -> value instanceof Boolean;
        };
    }

    /**
     * 校验集合字面量的每一项类型。
     */
    public boolean acceptsLiterals(Collection<?> values) {
        return values.stream().allMatch(this::acceptsLiteral);
    }

    /**
     * 校验区间字面量：两个数值。
     */
    public boolean acceptsRange(List<?> values) {
        return type == Type.NUMBER
                && values.size() == 2
                && values.stream().allMatch(Number.class::isInstance);
    }
}
