package com.approval.workflow.condition;

/**
 * 条件表达式解析或校验失败。
 *
 * <p>保存流程定义时抛出，用于拒绝不可解析、不可求值或可能产生歧义的条件配置。
 */
public class ConditionException extends RuntimeException {

    public ConditionException(String message) {
        super(message);
    }
}
