package com.approval.workflow.service;

import com.approval.approval.entity.WorkEffort;
import com.approval.approval.entity.WorkEffortNode;
import com.approval.approval.entity.WorkEffortPartyAssignment;
import com.approval.approval.entity.WorkEffortStatus;
import com.approval.approval.mapper.WorkEffortMapper;
import com.approval.approval.mapper.WorkEffortNodeMapper;
import com.approval.approval.mapper.WorkEffortPartyAssignmentMapper;
import com.approval.approval.mapper.WorkEffortStatusMapper;
import com.approval.common.BusinessException;
import com.approval.system.entity.SysUser;
import com.approval.workflow.entity.WorkflowTransition;
import com.approval.workflow.mapper.WorkflowTransitionMapper;
import com.approval.workflow.routing.TransitionRouter;
import com.approval.workflow.service.WorkflowDefinitionService.ResolvedFlow;
import com.approval.workflow.service.WorkflowDefinitionService.ResolvedNode;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 工作流运行层：work_effort / work_effort_node / work_effort_party_assignment / work_effort_status
 * 的唯一写入方。定义层只读（{@link WorkflowDefinitionService}），单据状态由调用方维护。
 */
@Service
@RequiredArgsConstructor
@Transactional
public class WorkflowRuntimeService {

    static final String TASK_PENDING = "PENDING";
    static final String TASK_APPROVED = "APPROVED";
    static final String TASK_REJECTED = "REJECTED";
    static final String TASK_DONE = "DONE";
    static final String TASK_CLOSED = "CLOSED";

    static final String SIBLING_COMPLETED = "SIBLING_COMPLETED";
    static final String SIBLING_REJECTED = "SIBLING_REJECTED";
    static final String INSTANCE_TERMINATED = "INSTANCE_TERMINATED";

    static final String NODE_WAITING = "WAITING";
    static final String NODE_RUNNING = "RUNNING";
    static final String NODE_COMPLETED = "COMPLETED";
    static final String NODE_FAILED = "FAILED";
    static final String NODE_SKIPPED = "SKIPPED";
    static final String NODE_CLOSED = "CLOSED";

    private static final String STATE_PENDING = "PENDING";

    private final WorkEffortMapper effortMapper;
    private final WorkEffortNodeMapper nodeMapper;
    private final WorkEffortPartyAssignmentMapper assignmentMapper;
    private final WorkEffortStatusMapper statusMapper;
    private final WorkflowTransitionMapper transitionMapper;

    @Transactional(readOnly = true)
    public WorkEffort find(Long orderId) {
        return effortMapper.findByOrderId(orderId);
    }

    @Transactional(readOnly = true)
    public WorkEffort require(Long orderId) {
        WorkEffort effort = effortMapper.findByOrderId(orderId);
        if (effort == null) {
            throw new BusinessException("审批实例不存在");
        }
        return effort;
    }

    /**
     * 审批截止校验：`deadline_at` 到期（<= now）时把实例置为 TERMINATED / APPROVAL_TIMEOUT，
     * 关闭未完成节点与未处理任务，然后抛出 {@link ApprovalExpiredException}。
     * 调用方事务需配置 noRollbackFor，否则终止写入会被回滚。
     */
    public void ensureNotExpired(WorkEffort effort, OffsetDateTime now) {
        if (!STATE_PENDING.equals(effort.getCurrentState())) {
            return;
        }
        OffsetDateTime deadline = effort.getDeadlineAt();
        if (deadline == null || deadline.isAfter(now)) {
            return;
        }
        terminateAsExpired(effort, now);
        throw new ApprovalExpiredException("审批已超时终止");
    }

    private void terminateAsExpired(WorkEffort effort, OffsetDateTime now) {
        WorkEffortNode node = currentNodeOrNull(effort);
        closeUnfinishedNodes(effort.getId(), now);
        closeRemainingAssignments(effort.getId(), INSTANCE_TERMINATED, now);
        recordAction(effort, node, null, "SYSTEM", null, "TERMINATE",
                "审批超过截止时间", STATE_PENDING, "TERMINATED");
        close(effort, "TERMINATED", "APPROVAL_TIMEOUT", now);
    }

    @Transactional(readOnly = true)
    public List<WorkEffortNode> nodes(Long effortId) {
        return effortId == null ? List.of() : nodeMapper.findByInstance(effortId);
    }

    @Transactional(readOnly = true)
    public List<WorkEffortPartyAssignment> assignments(Long effortId) {
        return effortId == null ? List.of() : assignmentMapper.findByInstance(effortId);
    }

    @Transactional(readOnly = true)
    public List<WorkEffortStatus> statuses(Long effortId) {
        return effortId == null ? List.of() : statusMapper.findByInstance(effortId);
    }

    @Transactional(readOnly = true)
    public List<WorkEffortPartyAssignment> assignmentsOfNode(Long nodeInstanceId) {
        return assignmentMapper.findByNode(nodeInstanceId);
    }

    @Transactional(readOnly = true)
    public List<Long> doneEffortIds(Long assigneeId) {
        return assignmentMapper.findByAssigneeDone(assigneeId).stream()
                .map(WorkEffortPartyAssignment::getInstanceId)
                .distinct()
                .toList();
    }

    @Transactional(readOnly = true)
    public List<WorkEffort> effortsByIds(List<Long> ids) {
        return ids.isEmpty() ? List.of() : effortMapper.selectBatchIds(ids);
    }

    /**
     * 发起实例：按解析后的审批链创建实例、节点实例与人工任务，第一个节点直接进入 RUNNING。
     */
    public StartResult start(Long orderId, Long changeId, ResolvedFlow flow,
                             String handoffSummary, OffsetDateTime now) {
        WorkEffort effort = new WorkEffort();
        effort.setOrderId(orderId);
        effort.setFlowVersionId(flow.versionId());
        effort.setFlowCode(flow.flowCode());
        effort.setFlowVersionNo(flow.versionNo());
        effort.setFlowDefinitionSnapshot(flow.definitionSnapshot());
        effort.setCurrentState(STATE_PENDING);
        effort.setCurrentChangeId(changeId);
        effort.setStateVersion(0);
        effort.setRoundNo(1);
        effort.setStartedAt(now);
        effortMapper.insert(effort);

        WorkEffortNode firstNode = null;
        int step = 1;
        for (ResolvedNode nodeDef : flow.nodes()) {
            WorkEffortNode node = buildNode(effort.getId(), changeId, nodeDef, step, now,
                    flow.versionId(), flow.versionNo());
            nodeMapper.insert(node);
            if (step == 1) {
                firstNode = node;
            }
            int index = 0;
            for (SysUser approver : nodeDef.approvers()) {
                assignmentMapper.insert(buildTask(effort.getId(), node.getId(), changeId,
                        approver, handoffSummary));
            }
            step++;
        }

        effort.setCurrentNodeInstanceId(firstNode == null ? null : firstNode.getId());
        effort.setCurrentNodeCode(firstNode == null ? null : firstNode.getNodeCode());
        effortMapper.updateById(effort);

        return new StartResult(effort, firstNode);
    }

    /**
     * 同意当前节点：先校验审批是否超时，再完成任务并按流转条件推进。
     */
    @Transactional(noRollbackFor = ApprovalExpiredException.class)
    public Advance approve(WorkEffort effort, Long userId, String comment, OffsetDateTime now) {
        return approve(effort, userId, comment, java.util.Map.of(), now);
    }

    /**
     * 同意当前节点，带条件上下文。
     *
     * <p>下一节点由 {@code workflow_transition} 按优先级与条件决定；没有配置流转时
     * 退回“按顺序取下一个等待节点”，兼容尚未配置流转的定义。
     */
    @Transactional(noRollbackFor = ApprovalExpiredException.class)
    public Advance approve(WorkEffort effort, Long userId, String comment,
                           java.util.Map<String, Object> conditionContext, OffsetDateTime now) {
        ensureNotExpired(effort, now);
        WorkEffortNode node = currentNode(effort);
        WorkEffortPartyAssignment task = requirePendingTask(node, userId);

        completeTask(task, TASK_APPROVED, now);
        closeSiblings(node.getId(), task.getId(), TASK_DONE, SIBLING_COMPLETED, now);
        node.setState(NODE_COMPLETED);
        node.setFinishedAt(now);
        nodeMapper.updateById(node);

        WorkEffortNode next = nextNode(effort, node, conditionContext);
        if (next != null) {
            next.setState(NODE_RUNNING);
            next.setStartedAt(now);
            nodeMapper.updateById(next);
            movePointer(effort, next);
        }

        recordAction(effort, node, task, "USER", userId, "APPROVE", comment,
                STATE_PENDING, STATE_PENDING);
        return new Advance(next, next == null ? 0 : stepNo(effort.getId(), next.getId()));
    }

    /**
     * 驳回当前节点：先校验是否超时；未超时才完成任务、标记节点失败并跳过其余节点。
     */
    @Transactional(noRollbackFor = ApprovalExpiredException.class)
    public void reject(WorkEffort effort, Long userId, String comment, OffsetDateTime now) {
        ensureNotExpired(effort, now);
        WorkEffortNode node = currentNode(effort);
        WorkEffortPartyAssignment task = requirePendingTask(node, userId);

        completeTask(task, TASK_REJECTED, now);
        closeSiblings(node.getId(), task.getId(), TASK_CLOSED, SIBLING_REJECTED, now);
        node.setState(NODE_FAILED);
        node.setFinishedAt(now);
        nodeMapper.updateById(node);

        skipRemainingNodes(effort.getId());
        closeRemainingAssignments(effort.getId(), "NODE_CLOSED", now);
        recordAction(effort, node, task, "USER", userId, "REJECT", comment,
                STATE_PENDING, "REJECTED");
    }

    /**
     * 撤回：先校验是否超时；未超时才关闭未完成节点（CLOSED）与未处理任务。
     */
    @Transactional(noRollbackFor = ApprovalExpiredException.class)
    public void withdraw(WorkEffort effort, Long userId, OffsetDateTime now) {
        ensureNotExpired(effort, now);
        WorkEffortNode node = currentNodeOrNull(effort);
        closeUnfinishedNodes(effort.getId(), now);
        closeRemainingAssignments(effort.getId(), "INSTANCE_CANCELED", now);
        recordAction(effort, node, null, "USER", userId, "WITHDRAW", null,
                STATE_PENDING, "WITHDRAWN");
    }

    /**
     * 关闭实例终态。单据侧状态由调用方同步。
     */
    public void close(WorkEffort effort, String state, String terminalReason, OffsetDateTime now) {
        int version = versionOf(effort.getStateVersion());
        int rows = effortMapper.update(null, Wrappers.<WorkEffort>lambdaUpdate()
                .eq(WorkEffort::getId, effort.getId())
                .eq(WorkEffort::getStateVersion, version)
                .set(WorkEffort::getCurrentState, state)
                .set(WorkEffort::getTerminalReason, terminalReason)
                .set(WorkEffort::getClosedAt, now)
                .set(WorkEffort::getStateVersion, version + 1));
        if (rows == 0) {
            throw new BusinessException("流程实例状态已变化，请刷新后重试");
        }
        effort.setCurrentState(state);
        effort.setTerminalReason(terminalReason);
        effort.setClosedAt(now);
        effort.setStateVersion(version + 1);
    }

    public void recordAction(WorkEffort effort, WorkEffortNode node, WorkEffortPartyAssignment task,
                            String actorType, Long operatorId, String actionType, String opinion,
                            String fromState, String toState) {
        if (effort == null) {
            return;
        }
        WorkEffortStatus record = new WorkEffortStatus();
        record.setInstanceId(effort.getId());
        record.setNodeInstanceId(node == null ? null : node.getId());
        record.setTaskId(task == null ? null : task.getId());
        record.setChangeId(effort.getCurrentChangeId());
        record.setActorType(actorType);
        record.setActorId(operatorId == null ? null : String.valueOf(operatorId));
        record.setOperatorUserId(operatorId);
        record.setActionType(actionType);
        record.setOpinion(opinion);
        record.setFromState(fromState);
        record.setToState(toState);
        record.setIdempotencyKey(UUID.randomUUID().toString());
        statusMapper.insert(record);
    }

    /**
     * 删除暂存/已撤回单据时清理运行态数据，顺序：流水 → 任务 → 节点 → 实例。
     */
    public void purgeByOrderId(Long orderId) {
        WorkEffort effort = effortMapper.findByOrderId(orderId);
        if (effort == null) {
            return;
        }
        statusMapper.delete(Wrappers.lambdaQuery(WorkEffortStatus.class)
                .eq(WorkEffortStatus::getInstanceId, effort.getId()));
        assignmentMapper.delete(Wrappers.lambdaQuery(WorkEffortPartyAssignment.class)
                .eq(WorkEffortPartyAssignment::getInstanceId, effort.getId()));
        nodeMapper.delete(Wrappers.lambdaQuery(WorkEffortNode.class)
                .eq(WorkEffortNode::getInstanceId, effort.getId()));
        effortMapper.deleteById(effort.getId());
    }

    public Long firstAssignee(Long nodeInstanceId) {
        List<WorkEffortPartyAssignment> list = assignmentMapper.findByNode(nodeInstanceId);
        return list.isEmpty() ? null : list.get(0).getAssigneeUserId();
    }

    public int stepNo(Long effortId, Long nodeInstanceId) {
        List<WorkEffortNode> nodes = nodeMapper.findByInstance(effortId);
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).getId().equals(nodeInstanceId)) {
                return i + 1;
            }
        }
        return 1;
    }

    public WorkEffortNode currentNode(WorkEffort effort) {
        WorkEffortNode node = currentNodeOrNull(effort);
        if (node == null) {
            throw new BusinessException("流程实例没有当前节点");
        }
        return node;
    }

    public WorkEffortPartyAssignment requirePendingTask(WorkEffortNode node, Long userId) {
        WorkEffortPartyAssignment assignment = assignmentMapper.findPending(node.getId(), userId);
        if (assignment == null) {
            throw BusinessException.forbidden("当前步骤不是由你审批");
        }
        return assignment;
    }

    private WorkEffortNode currentNodeOrNull(WorkEffort effort) {
        if (effort.getCurrentNodeInstanceId() == null) {
            return null;
        }
        WorkEffortNode node = nodeMapper.selectById(effort.getCurrentNodeInstanceId());
        if (node == null) {
            throw new BusinessException("当前节点不存在");
        }
        return node;
    }

    private WorkEffortNode buildNode(Long effortId, Long changeId, ResolvedNode def, int step,
                                     OffsetDateTime now, Long flowVersionId, Integer flowVersionNo) {
        WorkEffortNode node = new WorkEffortNode();
        node.setInstanceId(effortId);
        node.setFlowVersionId(flowVersionId);
        node.setFlowVersionNo(flowVersionNo);
        node.setNodeDefinitionId(def.definitionId());
        node.setNodeCode(def.nodeCode());
        node.setNodeType("MANUAL_APPROVAL");
        node.setNodeName(def.nodeName());
        node.setNodeOrder(step);
        node.setChangeId(changeId);
        node.setRoundNo(1);
        node.setCompletionMode("ANY");
        node.setState(step == 1 ? NODE_RUNNING : NODE_WAITING);
        if (step == 1) {
            node.setStartedAt(now);
        }
        return node;
    }

    private WorkEffortPartyAssignment buildTask(Long effortId, Long nodeId, Long changeId,
                                                SysUser approver, String handoffSummary) {
        WorkEffortPartyAssignment task = new WorkEffortPartyAssignment();
        task.setInstanceId(effortId);
        task.setNodeInstanceId(nodeId);
        task.setChangeId(changeId);
        task.setCreationReason("BASELINE_FALLBACK");
        task.setHandoffSummary(handoffSummary);
        task.setRoundNo(1);
        task.setAssigneeUserId(approver.getId());
        task.setAssigneeName(displayName(approver));
        task.setAssigneeSnapshot("{}");
        task.setStatus(TASK_PENDING);
        task.setActionVersion(0);
        return task;
    }

    private String displayName(com.approval.system.entity.SysUser user) {
        String nickname = user.getNickname();
        return nickname == null || nickname.isBlank() ? user.getUsername() : nickname;
    }

    private WorkEffortNode nextWaitingNode(Long effortId, Long currentNodeId) {
        boolean after = false;
        for (WorkEffortNode node : nodeMapper.findByInstance(effortId)) {
            if (after && NODE_WAITING.equals(node.getState())) {
                return node;
            }
            if (node.getId().equals(currentNodeId)) {
                after = true;
            }
        }
        return null;
    }

    /**
     * 按流转条件选下一节点。
     *
     * <p>版本下配置了流转时，按优先级取第一条命中的流转，再映射到已创建的节点实例；
     * 目标为 END 或未预建节点时返回 {@code null}，由调用方按终态处理。
     * 版本下没有配置流转时退回顺序推进，兼容尚未配置流转的定义。
     */
    private WorkEffortNode nextNode(WorkEffort effort, WorkEffortNode current,
                                    java.util.Map<String, Object> conditionContext) {
        List<WorkflowTransition> transitions = transitionMapper.findByFrom(
                effort.getFlowVersionId(), current.getNodeDefinitionId());
        if (transitions.isEmpty()) {
            return nextWaitingNode(effort.getId(), current.getId());
        }
        WorkflowTransition selected = TransitionRouter.select(transitions, conditionContext)
                .orElseThrow(() -> new BusinessException(
                        "没有匹配的流转条件：" + current.getNodeCode()));
        // 目标是 END 或未预建节点时没有实例，返回 null 交给调用方按终态处理
        return nodeInstanceOf(effort.getId(), selected.getToNodeId());
    }

    private WorkEffortNode nodeInstanceOf(Long effortId, Long nodeDefinitionId) {
        if (nodeDefinitionId == null) {
            return null;
        }
        for (WorkEffortNode node : nodeMapper.findByInstance(effortId)) {
            if (nodeDefinitionId.equals(node.getNodeDefinitionId())
                    && NODE_WAITING.equals(node.getState())) {
                return node;
            }
        }
        return null;
    }

    private void completeTask(WorkEffortPartyAssignment task, String finalStatus, OffsetDateTime now) {
        int version = versionOf(task.getActionVersion());
        int rows = assignmentMapper.update(null, Wrappers.<WorkEffortPartyAssignment>lambdaUpdate()
                .eq(WorkEffortPartyAssignment::getId, task.getId())
                .eq(WorkEffortPartyAssignment::getActionVersion, version)
                .set(WorkEffortPartyAssignment::getStatus, finalStatus)
                .set(WorkEffortPartyAssignment::getCompletedAt, now)
                .set(WorkEffortPartyAssignment::getActionVersion, version + 1));
        if (rows == 0) {
            throw new BusinessException("任务已被他人处理，请刷新后重试");
        }
        task.setStatus(finalStatus);
        task.setCompletedAt(now);
        task.setActionVersion(version + 1);
    }

    /**
     * 同节点 ANY 收尾：其余 PENDING 任务写 DONE/CLOSED 并记录 close_reason 与完成时间。
     * 条件更新失败（别人已处理）时跳过，不阻断主流程。
     */
    private void closeSiblings(Long nodeInstanceId, Long exceptTaskId, String finalStatus,
                               String closeReason, OffsetDateTime now) {
        for (WorkEffortPartyAssignment sibling : assignmentMapper.findByNode(nodeInstanceId)) {
            if (sibling.getId().equals(exceptTaskId) || !TASK_PENDING.equals(sibling.getStatus())) {
                continue;
            }
            int version = versionOf(sibling.getActionVersion());
            int rows = assignmentMapper.update(null, Wrappers.<WorkEffortPartyAssignment>lambdaUpdate()
                    .eq(WorkEffortPartyAssignment::getId, sibling.getId())
                    .eq(WorkEffortPartyAssignment::getActionVersion, version)
                    .set(WorkEffortPartyAssignment::getStatus, finalStatus)
                    .set(WorkEffortPartyAssignment::getCloseReason, closeReason)
                    .set(WorkEffortPartyAssignment::getCompletedAt, now)
                    .set(WorkEffortPartyAssignment::getActionVersion, version + 1));
            if (rows > 0) {
                sibling.setStatus(finalStatus);
                sibling.setCloseReason(closeReason);
                sibling.setCompletedAt(now);
                sibling.setActionVersion(version + 1);
            }
        }
    }

    /**
     * 推进实例当前节点指针：按 state_version 条件更新，冲突时抛业务异常。
     */
    private void movePointer(WorkEffort effort, WorkEffortNode next) {
        int version = versionOf(effort.getStateVersion());
        int rows = effortMapper.update(null, Wrappers.<WorkEffort>lambdaUpdate()
                .eq(WorkEffort::getId, effort.getId())
                .eq(WorkEffort::getStateVersion, version)
                .set(WorkEffort::getCurrentNodeInstanceId, next.getId())
                .set(WorkEffort::getCurrentNodeCode, next.getNodeCode())
                .set(WorkEffort::getStateVersion, version + 1));
        if (rows == 0) {
            throw new BusinessException("流程实例状态已变化，请刷新后重试");
        }
        effort.setCurrentNodeInstanceId(next.getId());
        effort.setCurrentNodeCode(next.getNodeCode());
        effort.setStateVersion(version + 1);
    }

    private int versionOf(Integer version) {
        return version == null ? 0 : version;
    }

    private void skipRemainingNodes(Long effortId) {
        for (WorkEffortNode node : nodeMapper.findByInstance(effortId)) {
            if (NODE_WAITING.equals(node.getState()) || NODE_RUNNING.equals(node.getState())) {
                node.setState(NODE_SKIPPED);
                node.setFinishedAt(OffsetDateTime.now());
                nodeMapper.updateById(node);
            }
        }
    }

    private void closeRemainingAssignments(Long effortId, String closeReason, OffsetDateTime now) {
        for (WorkEffortPartyAssignment task : assignmentMapper.findByInstance(effortId)) {
            if (TASK_PENDING.equals(task.getStatus())) {
                task.setStatus(TASK_CLOSED);
                task.setCloseReason(closeReason);
                task.setCompletedAt(now);
                assignmentMapper.updateById(task);
            }
        }
    }

    /**
     * 实例终止（撤回/删除/超时）：未完成节点写 CLOSED，已完成的节点不改写。
     */
    private void closeUnfinishedNodes(Long effortId, OffsetDateTime now) {
        for (WorkEffortNode node : nodeMapper.findByInstance(effortId)) {
            if (NODE_WAITING.equals(node.getState()) || NODE_RUNNING.equals(node.getState())) {
                node.setState(NODE_CLOSED);
                node.setFinishedAt(now);
                nodeMapper.updateById(node);
            }
        }
    }

    public record StartResult(WorkEffort effort, WorkEffortNode firstNode) {
    }

    public record Advance(WorkEffortNode nextNode, int stepNo) {
    }
}
