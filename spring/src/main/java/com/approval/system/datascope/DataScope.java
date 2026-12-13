package com.approval.system.datascope;

import java.util.Objects;
import java.util.Set;

/**
 * 当前用户的数据范围。
 *
 * <p>多角色按“最宽”合并：ALL &gt; DEPT_AND_CHILD &gt; DEPT &gt; CUSTOM &gt; SELF。
 * 只影响“查询/查看”面，不替代审批任务归属校验。
 */
public record DataScope(Type type, Long userId, Long deptId, Set<Long> deptIds) {

    public enum Type {
        ALL,
        DEPT_AND_CHILD,
        DEPT,
        CUSTOM,
        SELF
    }

    public boolean unrestricted() {
        return type == Type.ALL;
    }

    /**
     * 是否允许查看某张单据（申请人 + 单据部门）。
     */
    public boolean canView(Long applicantId, Long orderDeptId) {
        return switch (type) {
            case ALL -> true;
            case SELF -> Objects.equals(userId, applicantId);
            case DEPT -> deptId != null && deptId.equals(orderDeptId);
            case DEPT_AND_CHILD, CUSTOM -> orderDeptId != null && deptIds.contains(orderDeptId);
        };
    }
}
