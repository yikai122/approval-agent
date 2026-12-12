package com.approval.workflow.service;

import com.approval.common.BusinessException;

/**
 * 审批超过截止时间。抛出前实例已被置为 TERMINATED / APPROVAL_TIMEOUT，
 * 因此调用方事务必须使用 noRollbackFor，避免终止写入被回滚。
 */
public class ApprovalExpiredException extends BusinessException {

    public ApprovalExpiredException(String message) {
        super(message);
    }
}
