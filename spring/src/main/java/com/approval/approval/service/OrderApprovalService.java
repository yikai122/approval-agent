package com.approval.approval.service;

import com.approval.approval.dto.OrderCreateRequest;
import com.approval.approval.dto.OrderHeaderView;
import com.approval.approval.dto.OrderItemView;
import com.approval.approval.dto.OrderTaskView;
import com.approval.approval.entity.OrderHeader;
import com.approval.approval.entity.OrderHeaderChange;
import com.approval.approval.entity.OrderItem;
import com.approval.approval.entity.WorkEffort;
import com.approval.approval.entity.WorkEffortNode;
import com.approval.approval.entity.WorkEffortPartyAssignment;
import com.approval.approval.entity.WorkEffortStatus;
import com.approval.approval.mapper.OrderHeaderMapper;
import com.approval.common.BusinessException;
import com.approval.common.PageResult;
import com.approval.security.LoginUser;
import com.approval.system.entity.SysDepartment;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysUserMapper;
import com.approval.workflow.service.ApprovalExpiredException;
import com.approval.workflow.service.WorkflowDefinitionService;
import com.approval.workflow.service.WorkflowDefinitionService.ResolvedFlow;
import com.approval.workflow.service.WorkflowRuntimeService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 单据审批应用服务：编排单据文档（{@link OrderDocumentService}）与流程运行（{@link WorkflowRuntimeService}），
 * 不做表级 CRUD，也不直接持有单据/运行态 mapper。
 */
@Service
@RequiredArgsConstructor
public class OrderApprovalService {

    private static final String NODE_COMPLETED = "COMPLETED";
    private static final String NODE_FAILED = "FAILED";
    private static final String NODE_SKIPPED = "SKIPPED";
    private static final String TASK_CLOSED = "CLOSED";

    private final OrderDocumentService documentService;
    private final WorkflowRuntimeService runtime;
    private final WorkflowDefinitionService workflowService;
    private final OrderHeaderMapper orderMapper;
    private final SysUserMapper userMapper;
    private final SysDepartmentMapper departmentMapper;

    @Transactional
    public Long create(LoginUser applicant, OrderCreateRequest body) {
        SysUser user = requireUser(applicant);
        SysDepartment department = departmentOf(user);
        ResolvedFlow flow = workflowService.resolve(body.orderType(), user);
        List<WorkflowDefinitionService.ResolvedNode> chain = flow.nodes();
        OffsetDateTime now = OffsetDateTime.now();

        OrderHeader order = documentService.createSubmitted(user, department, body,
                chain.size(), chain.get(0).approver().getId(), now);

        WorkflowRuntimeService.StartResult started = runtime.start(order.getId(),
                order.getCurrentChangeId(), flow, "部门主管→管理员两级审批", now);
        runtime.recordAction(started.effort(), started.firstNode(), null, "USER", user.getId(),
                "SUBMIT", null, null, OrderDocumentService.STATUS_PENDING);
        return order.getId();
    }

    public PageResult<OrderHeaderView> pageMine(Long applicantId, long pageNo, long pageSize,
                                                String status, String orderType) {
        LambdaQueryWrapper<OrderHeader> wrapper = Wrappers.lambdaQuery(OrderHeader.class)
                .eq(OrderHeader::getApplicantId, applicantId)
                .eq(StringUtils.hasText(status), OrderHeader::getStatus, status)
                .eq(StringUtils.hasText(orderType), OrderHeader::getOrderType, orderType)
                .orderByDesc(OrderHeader::getId);
        return page(wrapper, pageNo, pageSize, applicantId);
    }

    public PageResult<OrderHeaderView> pageTodo(Long approverId, long pageNo, long pageSize) {
        LambdaQueryWrapper<OrderHeader> wrapper = Wrappers.lambdaQuery(OrderHeader.class)
                .eq(OrderHeader::getStatus, OrderDocumentService.STATUS_PENDING)
                .eq(OrderHeader::getCurrentApproverId, approverId)
                .orderByAsc(OrderHeader::getSubmittedAt);
        return page(wrapper, pageNo, pageSize, approverId);
    }

    public PageResult<OrderHeaderView> pageDone(Long assigneeId, long pageNo, long pageSize) {
        List<Long> instanceIds = runtime.doneEffortIds(assigneeId);
        if (instanceIds.isEmpty()) {
            return new PageResult<>(List.of(), 0, pageNo, pageSize);
        }
        List<Long> orderIds = runtime.effortsByIds(instanceIds).stream()
                .map(WorkEffort::getOrderId)
                .distinct()
                .toList();
        if (orderIds.isEmpty()) {
            return new PageResult<>(List.of(), 0, pageNo, pageSize);
        }
        LambdaQueryWrapper<OrderHeader> wrapper = Wrappers.lambdaQuery(OrderHeader.class)
                .in(OrderHeader::getId, orderIds)
                .orderByDesc(OrderHeader::getId);
        return page(wrapper, pageNo, pageSize, assigneeId);
    }

    public OrderHeaderView get(Long id, LoginUser user) {
        OrderHeader order = documentService.require(id);
        WorkEffort effort = runtime.find(id);
        List<WorkEffortNode> nodes = runtime.nodes(effort == null ? null : effort.getId());
        assertVisible(order, nodes, user);

        OrderHeaderChange change = documentService.currentChange(order);
        List<OrderItem> items = documentService.items(change == null ? null : change.getId());
        return toView(order, change, items, nodes, effort, user.getId());
    }

    @Transactional(noRollbackFor = ApprovalExpiredException.class)
    public void approve(Long id, LoginUser user, String comment) {
        OrderHeader order = documentService.requirePending(id);
        WorkEffort effort = runtime.require(id);
        OffsetDateTime now = OffsetDateTime.now();

        WorkflowRuntimeService.Advance advance;
        try {
            advance = runtime.approve(effort, user.getId(), comment, now);
        } catch (ApprovalExpiredException expired) {
            // 超时终止：单据状态按文档保持原值，只清掉当前审批人，避免死单留在待办
            documentService.clearCurrentApprover(order.getId());
            throw expired;
        }
        WorkEffortNode next = advance.nextNode();

        if (next == null) {
            order.setStatus(OrderDocumentService.STATUS_APPROVED);
            order.setFinishedAt(now);
            order.setCurrentApproverId(null);
            documentService.update(order);
            documentService.clearCurrentApprover(order.getId());
            runtime.close(effort, OrderDocumentService.STATUS_APPROVED, "FINAL_APPROVED", now);
        } else {
            order.setCurrentApproverId(runtime.firstAssignee(next.getId()));
            order.setCurrentStep(advance.stepNo());
            documentService.update(order);
        }
    }

    @Transactional(noRollbackFor = ApprovalExpiredException.class)
    public void reject(Long id, LoginUser user, String comment) {
        if (!StringUtils.hasText(comment)) {
            throw new BusinessException("驳回必须填写意见");
        }
        OrderHeader order = documentService.requirePending(id);
        WorkEffort effort = runtime.require(id);
        OffsetDateTime now = OffsetDateTime.now();

        try {
            runtime.reject(effort, user.getId(), comment, now);
        } catch (ApprovalExpiredException expired) {
            documentService.clearCurrentApprover(order.getId());
            throw expired;
        }

        order.setStatus(OrderDocumentService.STATUS_REJECTED);
        order.setFinishedAt(now);
        order.setCurrentApproverId(null);
        documentService.update(order);
        documentService.clearCurrentApprover(order.getId());
        runtime.close(effort, OrderDocumentService.STATUS_REJECTED, "FINAL_REJECTED", now);
    }

    @Transactional(noRollbackFor = ApprovalExpiredException.class)
    public void withdraw(Long id, LoginUser user) {
        OrderHeader order = documentService.requirePending(id);
        if (!order.getApplicantId().equals(user.getId())) {
            throw BusinessException.forbidden("只有申请人可以撤回");
        }
        WorkEffort effort = runtime.require(id);
        OffsetDateTime now = OffsetDateTime.now();

        try {
            runtime.withdraw(effort, user.getId(), now);
        } catch (ApprovalExpiredException expired) {
            documentService.clearCurrentApprover(order.getId());
            throw expired;
        }

        order.setStatus(OrderDocumentService.STATUS_WITHDRAWN);
        order.setFinishedAt(now);
        order.setCurrentApproverId(null);
        documentService.update(order);
        documentService.clearCurrentApprover(order.getId());
        runtime.close(effort, OrderDocumentService.STATUS_WITHDRAWN, "APPLICANT_CANCELED", now);
    }

    @Transactional
    public Long createDraft(LoginUser applicant, OrderCreateRequest body) {
        SysUser user = requireUser(applicant);
        SysDepartment department = departmentOf(user);
        OrderHeader order = documentService.createDraft(user, department, body, OffsetDateTime.now());
        return order.getId();
    }

    @Transactional
    public void updateDraft(Long id, LoginUser applicant, OrderCreateRequest body) {
        OrderHeader order = documentService.require(id);
        if (!order.getApplicantId().equals(applicant.getId())) {
            throw BusinessException.forbidden("只有申请人可以修改单据");
        }
        if (!OrderDocumentService.STATUS_DRAFT.equals(order.getStatus())) {
            throw new BusinessException("只有暂存单据可以修改");
        }
        SysDepartment department = departmentOf(requireUser(applicant));
        documentService.updateDraft(order, department, body, OffsetDateTime.now());
    }

    @Transactional
    public void submit(Long id, LoginUser applicant) {
        OrderHeader order = documentService.require(id);
        if (!order.getApplicantId().equals(applicant.getId())) {
            throw BusinessException.forbidden("只有申请人可以提交单据");
        }
        if (!OrderDocumentService.STATUS_DRAFT.equals(order.getStatus())) {
            throw new BusinessException("只有暂存单据可以提交");
        }
        SysUser user = requireUser(applicant);
        OrderHeaderChange change = documentService.currentChange(order);
        if (change == null) {
            throw new BusinessException("单据缺少内容");
        }

        ResolvedFlow flow = workflowService.resolve(order.getOrderType(), user);
        List<WorkflowDefinitionService.ResolvedNode> chain = flow.nodes();
        OffsetDateTime now = OffsetDateTime.now();

        WorkflowRuntimeService.StartResult started =
                runtime.start(order.getId(), change.getId(), flow, "提交单据", now);
        documentService.markSubmitted(order, chain.size(), chain.get(0).approver().getId(), now);

        runtime.recordAction(started.effort(), started.firstNode(), null, "USER", user.getId(),
                "SUBMIT", null, OrderDocumentService.STATUS_DRAFT,
                OrderDocumentService.STATUS_PENDING);
    }

    @Transactional
    public void deleteDraft(Long id, LoginUser applicant) {
        OrderHeader order = documentService.require(id);
        if (!order.getApplicantId().equals(applicant.getId())) {
            throw BusinessException.forbidden("只有申请人可以删除单据");
        }
        if (!OrderDocumentService.STATUS_DRAFT.equals(order.getStatus())
                && !OrderDocumentService.STATUS_WITHDRAWN.equals(order.getStatus())) {
            throw new BusinessException("只有暂存或已撤回的单据可以删除");
        }
        runtime.purgeByOrderId(id);
        documentService.delete(id);
    }

    private PageResult<OrderHeaderView> page(LambdaQueryWrapper<OrderHeader> wrapper, long pageNo,
                                             long pageSize, Long viewerId) {
        IPage<OrderHeader> result = orderMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        List<Long> orderIds = result.getRecords().stream().map(OrderHeader::getId).toList();
        Map<Long, OrderHeaderChange> changes = documentService.latestChanges(orderIds);

        List<OrderHeaderView> records = result.getRecords().stream()
                .map(order -> toView(order, changes.get(order.getId()), List.of(), List.of(), null, viewerId))
                .toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    private SysUser requireUser(LoginUser applicant) {
        SysUser user = userMapper.selectById(applicant.getId());
        if (user == null) {
            throw BusinessException.notFound("申请人不存在");
        }
        return user;
    }

    private SysDepartment departmentOf(SysUser user) {
        return user.getDeptId() == null ? null : departmentMapper.selectById(user.getDeptId());
    }

    private void assertVisible(OrderHeader order, List<WorkEffortNode> nodes, LoginUser user) {
        boolean applicant = order.getApplicantId().equals(user.getId());
        boolean approver = nodes.stream()
                .flatMap(node -> runtime.assignmentsOfNode(node.getId()).stream())
                .anyMatch(assignment -> assignment.getAssigneeUserId().equals(user.getId()));
        boolean admin = user.getRoles().contains("ADMIN");
        if (!applicant && !approver && !admin) {
            throw BusinessException.forbidden("无权查看该审批单");
        }
    }

    private OrderHeaderView toView(OrderHeader order, OrderHeaderChange change,
                                   List<OrderItem> items, List<WorkEffortNode> nodes,
                                   WorkEffort effort, Long viewerId) {
        Map<Long, WorkEffortPartyAssignment> assignmentByNode = new HashMap<>();
        Map<Long, String> opinionByNode = new HashMap<>();
        if (effort != null) {
            for (WorkEffortPartyAssignment assignment : runtime.assignments(effort.getId())) {
                assignmentByNode.putIfAbsent(assignment.getNodeInstanceId(), assignment);
            }
            for (WorkEffortStatus record : runtime.statuses(effort.getId())) {
                if (record.getNodeInstanceId() != null && record.getOpinion() != null) {
                    opinionByNode.put(record.getNodeInstanceId(), record.getOpinion());
                }
            }
        }

        List<OrderTaskView> taskViews = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            WorkEffortNode node = nodes.get(i);
            WorkEffortPartyAssignment assignment = assignmentByNode.get(node.getId());
            taskViews.add(new OrderTaskView(
                    i + 1,
                    node.getNodeName(),
                    assignment == null ? null : assignment.getAssigneeUserId(),
                    assignment == null ? null : assignment.getAssigneeName(),
                    taskStatus(node, assignment),
                    opinionByNode.get(node.getId()),
                    node.getFinishedAt()));
        }

        List<OrderItemView> itemViews = items.stream()
                .map(item -> new OrderItemView(item.getSeqNo(), item.getItemName(),
                        item.getDescription(), item.getQuantity(), item.getUnitPrice(), item.getAmount()))
                .toList();

        String currentApproverName = taskViews.stream()
                .filter(task -> task.stepNo().equals(order.getCurrentStep()))
                .map(OrderTaskView::assigneeName)
                .findFirst()
                .orElse(null);

        boolean pending = OrderDocumentService.STATUS_PENDING.equals(order.getStatus());
        boolean canApprove = viewerId != null && pending
                && viewerId.equals(order.getCurrentApproverId());
        boolean canWithdraw = viewerId != null && pending
                && viewerId.equals(order.getApplicantId());

        return new OrderHeaderView(
                order.getId(),
                order.getOrderNo(),
                change == null ? null : change.getTitle(),
                order.getOrderType(),
                change == null ? null : change.getReason(),
                change == null ? null : change.getTotalAmount(),
                order.getStatus(),
                order.getDocumentStatus(),
                order.getApplicantId(),
                order.getApplicantName(),
                order.getDeptId(),
                order.getDeptName(),
                order.getCurrentStep(),
                order.getTotalSteps(),
                order.getCurrentApproverId(),
                currentApproverName,
                order.getSubmittedAt(),
                order.getFinishedAt(),
                canApprove,
                canWithdraw,
                itemViews,
                taskViews);
    }

    private String taskStatus(WorkEffortNode node, WorkEffortPartyAssignment assignment) {
        if (NODE_COMPLETED.equals(node.getState())) {
            return "APPROVED";
        }
        if (NODE_FAILED.equals(node.getState())) {
            return "REJECTED";
        }
        if (NODE_SKIPPED.equals(node.getState())
                || (assignment != null && TASK_CLOSED.equals(assignment.getStatus()))) {
            return "SKIPPED";
        }
        return "PENDING";
    }
}
