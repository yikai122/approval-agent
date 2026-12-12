package com.approval.approval.service;

import com.approval.approval.dto.OrderCreateRequest;
import com.approval.approval.dto.OrderHeaderView;
import com.approval.approval.dto.OrderItemRequest;
import com.approval.approval.dto.OrderItemView;
import com.approval.approval.dto.OrderTaskView;
import com.approval.approval.entity.OrderHeader;
import com.approval.approval.entity.OrderHeaderChange;
import com.approval.approval.entity.OrderItem;
import com.approval.approval.entity.WorkEffort;
import com.approval.approval.entity.WorkEffortNode;
import com.approval.approval.entity.WorkEffortPartyAssignment;
import com.approval.approval.entity.WorkEffortStatus;
import com.approval.approval.mapper.OrderHeaderChangeMapper;
import com.approval.approval.mapper.OrderHeaderMapper;
import com.approval.approval.mapper.OrderItemMapper;
import com.approval.approval.mapper.WorkEffortMapper;
import com.approval.approval.mapper.WorkEffortNodeMapper;
import com.approval.approval.mapper.WorkEffortPartyAssignmentMapper;
import com.approval.approval.mapper.WorkEffortStatusMapper;
import com.approval.common.BusinessException;
import com.approval.common.PageResult;
import com.approval.security.LoginUser;
import com.approval.system.entity.SysDepartment;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysUserMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderApprovalService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_WITHDRAWN = "WITHDRAWN";

    private static final String DOC_SUBMITTED = "SUBMITTED";
    private static final String TASK_PENDING = "PENDING";
    private static final String TASK_DONE = "DONE";
    private static final String TASK_CLOSED = "CLOSED";
    private static final String NODE_WAITING = "WAITING";
    private static final String NODE_RUNNING = "RUNNING";
    private static final String NODE_COMPLETED = "COMPLETED";
    private static final String NODE_FAILED = "FAILED";
    private static final String NODE_SKIPPED = "SKIPPED";

    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final OrderHeaderMapper orderMapper;
    private final OrderHeaderChangeMapper changeMapper;
    private final OrderItemMapper itemMapper;
    private final WorkEffortMapper effortMapper;
    private final WorkEffortNodeMapper nodeMapper;
    private final WorkEffortPartyAssignmentMapper assignmentMapper;
    private final WorkEffortStatusMapper statusMapper;
    private final SysUserMapper userMapper;
    private final SysDepartmentMapper departmentMapper;

    @Transactional
    public Long create(LoginUser applicant, OrderCreateRequest body) {
        SysUser user = userMapper.selectById(applicant.getId());
        if (user == null) {
            throw BusinessException.notFound("申请人不存在");
        }
        SysDepartment department = user.getDeptId() == null
                ? null : departmentMapper.selectById(user.getDeptId());

        List<Approver> chain = resolveChain(user, department);
        if (chain.isEmpty()) {
            throw new BusinessException("没有可用的审批人，请先配置部门主管或管理员");
        }

        OffsetDateTime now = OffsetDateTime.now();

        OrderHeader order = new OrderHeader();
        order.setOrderNo(nextOrderNo());
        order.setOrderType(body.orderType());
        order.setDocumentStatus(DOC_SUBMITTED);
        order.setStatus(STATUS_PENDING);
        order.setApplicantId(user.getId());
        order.setApplicantName(displayName(user));
        order.setDeptId(department == null ? null : department.getId());
        order.setDeptName(department == null ? null : department.getName());
        order.setCurrentStep(1);
        order.setTotalSteps(chain.size());
        order.setCurrentApproverId(chain.get(0).id());
        order.setSubmittedAt(now);
        orderMapper.insert(order);

        List<ItemDraft> drafts = normalizeItems(body);
        BigDecimal total = drafts.stream()
                .map(ItemDraft::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        OrderHeaderChange change = new OrderHeaderChange();
        change.setOrderId(order.getId());
        change.setChangeNo(1);
        change.setDeptId(department == null ? null : department.getId());
        change.setTitle(body.title());
        change.setInvoiceNo(body.invoiceNo());
        change.setCurrency("CNY");
        change.setTotalAmount(total);
        change.setReason(body.reason());
        change.setIsSynthetic(true);
        change.setSubmittedAt(now);
        changeMapper.insert(change);

        int seqNo = 1;
        for (ItemDraft draft : drafts) {
            OrderItem item = new OrderItem();
            item.setChangeId(change.getId());
            item.setSeqNo(seqNo++);
            item.setItemType("PURCHASE".equals(body.orderType()) ? "PURCHASE_ITEM" : "EXPENSE_ITEM");
            item.setItemName(draft.itemName());
            item.setDescription(draft.description());
            item.setQuantity(draft.quantity());
            item.setUnitPrice(draft.unitPrice());
            item.setAmount(draft.amount());
            itemMapper.insert(item);
        }

        order.setCurrentChangeId(change.getId());
        orderMapper.updateById(order);

        WorkEffort effort = new WorkEffort();
        effort.setOrderId(order.getId());
        effort.setFlowCode("EXPENSE_REIMBURSEMENT".equals(body.orderType())
                ? "EXPENSE_DEFAULT" : "PURCHASE_DEFAULT");
        effort.setFlowVersionNo(1);
        effort.setCurrentState(STATUS_PENDING);
        effort.setCurrentChangeId(change.getId());
        effort.setStateVersion(0);
        effort.setRoundNo(1);
        effort.setStartedAt(now);
        effortMapper.insert(effort);

        WorkEffortNode firstNode = null;
        int stepNo = 1;
        for (Approver approver : chain) {
            WorkEffortNode node = new WorkEffortNode();
            node.setInstanceId(effort.getId());
            node.setNodeCode("STEP_" + stepNo);
            node.setNodeType("MANUAL_APPROVAL");
            node.setNodeName(approver.stepName());
            node.setChangeId(change.getId());
            node.setRoundNo(1);
            node.setCompletionMode("ANY");
            node.setState(stepNo == 1 ? NODE_RUNNING : NODE_WAITING);
            if (stepNo == 1) {
                node.setStartedAt(now);
                firstNode = node;
            }
            nodeMapper.insert(node);

            WorkEffortPartyAssignment assignment = new WorkEffortPartyAssignment();
            assignment.setInstanceId(effort.getId());
            assignment.setNodeInstanceId(node.getId());
            assignment.setChangeId(change.getId());
            assignment.setCreationReason("BASELINE_FALLBACK");
            assignment.setHandoffSummary("部门主管→管理员两级审批");
            assignment.setRoundNo(1);
            assignment.setAssigneeUserId(approver.id());
            assignment.setAssigneeName(approver.name());
            assignment.setAssigneeSnapshot("{}");
            assignment.setStatus(TASK_PENDING);
            assignment.setActionVersion(0);
            assignmentMapper.insert(assignment);
            stepNo++;
        }

        effort.setCurrentNodeInstanceId(firstNode == null ? null : firstNode.getId());
        effort.setCurrentNodeCode(firstNode == null ? null : firstNode.getNodeCode());
        effortMapper.updateById(effort);

        recordAction(effort, firstNode, null, "USER", user.getId(), "SUBMIT", null, null, STATUS_PENDING);
        return order.getId();
    }

    public PageResult<OrderHeaderView> pageMine(Long applicantId, long pageNo, long pageSize, String status) {
        LambdaQueryWrapper<OrderHeader> wrapper = Wrappers.lambdaQuery(OrderHeader.class)
                .eq(OrderHeader::getApplicantId, applicantId)
                .eq(StringUtils.hasText(status), OrderHeader::getStatus, status)
                .orderByDesc(OrderHeader::getId);
        return page(wrapper, pageNo, pageSize);
    }

    public PageResult<OrderHeaderView> pageTodo(Long approverId, long pageNo, long pageSize) {
        LambdaQueryWrapper<OrderHeader> wrapper = Wrappers.lambdaQuery(OrderHeader.class)
                .eq(OrderHeader::getStatus, STATUS_PENDING)
                .eq(OrderHeader::getCurrentApproverId, approverId)
                .orderByAsc(OrderHeader::getSubmittedAt);
        return page(wrapper, pageNo, pageSize);
    }

    public OrderHeaderView get(Long id, LoginUser user) {
        OrderHeader order = require(id);
        WorkEffort effort = effortMapper.findByOrderId(id);
        List<WorkEffortNode> nodes = effort == null ? List.of() : nodeMapper.findByInstance(effort.getId());
        assertVisible(order, nodes, user);
        OrderHeaderChange change = currentChange(order);
        List<OrderItem> items = change == null ? List.of() : itemMapper.findByChange(change.getId());
        return toView(order, change, items, nodes, effort, user);
    }

    @Transactional
    public void approve(Long id, LoginUser user, String comment) {
        OrderHeader order = requirePending(id);
        WorkEffort effort = requireEffort(id);
        WorkEffortNode node = currentNode(effort);
        WorkEffortPartyAssignment assignment = requireAssignment(node, user);

        OffsetDateTime now = OffsetDateTime.now();
        completeAssignment(assignment, now);
        node.setState(NODE_COMPLETED);
        node.setFinishedAt(now);
        nodeMapper.updateById(node);

        WorkEffortNode next = nextWaitingNode(effort.getId(), node.getId());
        order.setCurrentApproverId(next == null ? null : firstAssignee(next.getId()));
        if (next == null) {
            finishOrder(order, effort, STATUS_APPROVED, "FINAL_APPROVED", now);
        } else {
            next.setState(NODE_RUNNING);
            next.setStartedAt(now);
            nodeMapper.updateById(next);
            effort.setCurrentNodeInstanceId(next.getId());
            effort.setCurrentNodeCode(next.getNodeCode());
            effortMapper.updateById(effort);
            order.setStatus(STATUS_PENDING);
            order.setCurrentStep(stepNo(effort.getId(), next.getId()));
        }
        orderMapper.updateById(order);
        recordAction(effort, node, assignment, "USER", user.getId(), "APPROVE", comment,
                STATUS_PENDING, STATUS_PENDING);
    }

    @Transactional
    public void reject(Long id, LoginUser user, String comment) {
        if (!StringUtils.hasText(comment)) {
            throw new BusinessException("驳回必须填写意见");
        }
        OrderHeader order = requirePending(id);
        WorkEffort effort = requireEffort(id);
        WorkEffortNode node = currentNode(effort);
        WorkEffortPartyAssignment assignment = requireAssignment(node, user);

        OffsetDateTime now = OffsetDateTime.now();
        completeAssignment(assignment, now);
        node.setState(NODE_FAILED);
        node.setFinishedAt(now);
        nodeMapper.updateById(node);

        skipRemainingNodes(effort.getId());
        finishOrder(order, effort, STATUS_REJECTED, "FINAL_REJECTED", now);
        recordAction(effort, node, assignment, "USER", user.getId(), "REJECT", comment,
                STATUS_PENDING, STATUS_REJECTED);
    }

    @Transactional
    public void withdraw(Long id, LoginUser user) {
        OrderHeader order = requirePending(id);
        if (!order.getApplicantId().equals(user.getId())) {
            throw BusinessException.forbidden("只有申请人可以撤回");
        }
        WorkEffort effort = requireEffort(id);
        skipRemainingNodes(effort.getId());
        closeRemainingAssignments(effort.getId());
        finishOrder(order, effort, STATUS_WITHDRAWN, "APPLICANT_CANCELED", OffsetDateTime.now());
        recordAction(effort, currentNode(effort), null, "USER", user.getId(), "WITHDRAW", null,
                STATUS_PENDING, STATUS_WITHDRAWN);
    }

    private PageResult<OrderHeaderView> page(LambdaQueryWrapper<OrderHeader> wrapper, long pageNo, long pageSize) {
        IPage<OrderHeader> result = orderMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        List<Long> orderIds = result.getRecords().stream().map(OrderHeader::getId).toList();
        Map<Long, OrderHeaderChange> changes = loadChanges(orderIds);

        List<OrderHeaderView> records = result.getRecords().stream()
                .map(order -> toView(order, changes.get(order.getId()), List.of(), List.of(), null, null))
                .toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    private Map<Long, OrderHeaderChange> loadChanges(List<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, OrderHeaderChange> result = new HashMap<>();
        changeMapper.selectList(Wrappers.lambdaQuery(OrderHeaderChange.class)
                        .in(OrderHeaderChange::getOrderId, orderIds)
                        .orderByDesc(OrderHeaderChange::getChangeNo))
                .forEach(change -> result.putIfAbsent(change.getOrderId(), change));
        return result;
    }

    private WorkEffortNode currentNode(WorkEffort effort) {
        if (effort.getCurrentNodeInstanceId() == null) {
            throw new BusinessException("流程实例没有当前节点");
        }
        WorkEffortNode node = nodeMapper.selectById(effort.getCurrentNodeInstanceId());
        if (node == null) {
            throw new BusinessException("当前节点不存在");
        }
        return node;
    }

    private WorkEffortPartyAssignment requireAssignment(WorkEffortNode node, LoginUser user) {
        WorkEffortPartyAssignment assignment = assignmentMapper.findPending(node.getId(), user.getId());
        if (assignment == null) {
            throw BusinessException.forbidden("当前步骤不是由你审批");
        }
        return assignment;
    }

    private WorkEffortNode nextWaitingNode(Long effortId, Long currentNodeId) {
        List<WorkEffortNode> nodes = nodeMapper.findByInstance(effortId);
        boolean after = false;
        for (WorkEffortNode node : nodes) {
            if (after && NODE_WAITING.equals(node.getState())) {
                return node;
            }
            if (node.getId().equals(currentNodeId)) {
                after = true;
            }
        }
        return null;
    }

    private Long firstAssignee(Long nodeInstanceId) {
        List<WorkEffortPartyAssignment> assignments = assignmentMapper.findByNode(nodeInstanceId);
        return assignments.isEmpty() ? null : assignments.get(0).getAssigneeUserId();
    }

    private int stepNo(Long effortId, Long nodeInstanceId) {
        List<WorkEffortNode> nodes = nodeMapper.findByInstance(effortId);
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).getId().equals(nodeInstanceId)) {
                return i + 1;
            }
        }
        return 1;
    }

    private void completeAssignment(WorkEffortPartyAssignment assignment, OffsetDateTime now) {
        assignment.setStatus(TASK_DONE);
        assignment.setCompletedAt(now);
        assignment.setActionVersion(assignment.getActionVersion() == null
                ? 1 : assignment.getActionVersion() + 1);
        assignmentMapper.updateById(assignment);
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

    private void closeRemainingAssignments(Long effortId) {
        for (WorkEffortPartyAssignment assignment : assignmentMapper.findByInstance(effortId)) {
            if (TASK_PENDING.equals(assignment.getStatus())) {
                assignment.setStatus(TASK_CLOSED);
                assignment.setCloseReason("INSTANCE_CANCELED");
                assignment.setCompletedAt(OffsetDateTime.now());
                assignmentMapper.updateById(assignment);
            }
        }
    }

    private void finishOrder(OrderHeader order, WorkEffort effort, String status,
                             String terminalReason, OffsetDateTime now) {
        order.setStatus(status);
        order.setFinishedAt(now);
        order.setCurrentApproverId(null);
        orderMapper.updateById(order);
        effort.setCurrentState(status);
        effort.setTerminalReason(terminalReason);
        effort.setClosedAt(now);
        effortMapper.updateById(effort);
    }

    private void recordAction(WorkEffort effort, WorkEffortNode node, WorkEffortPartyAssignment assignment,
                              String actorType, Long operatorId, String actionType, String opinion,
                              String fromState, String toState) {
        if (effort == null) {
            return;
        }
        WorkEffortStatus record = new WorkEffortStatus();
        record.setInstanceId(effort.getId());
        record.setNodeInstanceId(node == null ? null : node.getId());
        record.setTaskId(assignment == null ? null : assignment.getId());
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

    private List<ItemDraft> normalizeItems(OrderCreateRequest body) {
        if (body.items() != null && !body.items().isEmpty()) {
            List<ItemDraft> drafts = new ArrayList<>();
            for (OrderItemRequest item : body.items()) {
                BigDecimal amount = item.quantity().multiply(item.unitPrice())
                        .setScale(2, RoundingMode.HALF_UP);
                drafts.add(new ItemDraft(item.itemName(), item.description(),
                        item.quantity(), item.unitPrice(), amount));
            }
            return drafts;
        }
        throw new BusinessException("请至少填写一条明细");
    }

    private String nextOrderNo() {
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        return "SO" + OffsetDateTime.now().format(NO_FORMAT) + suffix;
    }

    private OrderHeaderChange currentChange(OrderHeader order) {
        if (order.getCurrentChangeId() != null) {
            OrderHeaderChange change = changeMapper.selectById(order.getCurrentChangeId());
            if (change != null) {
                return change;
            }
        }
        return changeMapper.findLatest(order.getId());
    }

    private List<Approver> resolveChain(SysUser applicant, SysDepartment department) {
        List<Approver> chain = new ArrayList<>();
        if (department != null && department.getManagerId() != null
                && !department.getManagerId().equals(applicant.getId())) {
            SysUser manager = userMapper.selectById(department.getManagerId());
            if (manager != null && Integer.valueOf(0).equals(manager.getStatus())) {
                chain.add(new Approver(manager.getId(), displayName(manager), "部门主管"));
            }
        }
        SysUser admin = userMapper.findFirstActiveAdmin();
        if (admin != null && !admin.getId().equals(applicant.getId())
                && chain.stream().noneMatch(item -> item.id().equals(admin.getId()))) {
            chain.add(new Approver(admin.getId(), displayName(admin), "系统管理员"));
        }
        return chain;
    }

    private OrderHeader require(Long id) {
        OrderHeader order = orderMapper.selectById(id);
        if (order == null) {
            throw BusinessException.notFound("审批单不存在");
        }
        return order;
    }

    private OrderHeader requirePending(Long id) {
        OrderHeader order = require(id);
        if (!STATUS_PENDING.equals(order.getStatus())) {
            throw new BusinessException("该审批单已结束，不能操作");
        }
        return order;
    }

    private WorkEffort requireEffort(Long orderId) {
        WorkEffort effort = effortMapper.findByOrderId(orderId);
        if (effort == null) {
            throw new BusinessException("流程实例缺失");
        }
        return effort;
    }

    private void assertVisible(OrderHeader order, List<WorkEffortNode> nodes, LoginUser user) {
        boolean applicant = order.getApplicantId().equals(user.getId());
        boolean approver = nodes.stream()
                .flatMap(node -> assignmentMapper.findByNode(node.getId()).stream())
                .anyMatch(assignment -> assignment.getAssigneeUserId().equals(user.getId()));
        boolean admin = user.getRoles().contains("ADMIN");
        if (!applicant && !approver && !admin) {
            throw BusinessException.forbidden("无权查看该审批单");
        }
    }

    private OrderHeaderView toView(OrderHeader order, OrderHeaderChange change,
                                   List<OrderItem> items, List<WorkEffortNode> nodes,
                                   WorkEffort effort, LoginUser user) {
        Map<Long, WorkEffortPartyAssignment> assignmentByNode = new HashMap<>();
        Map<Long, String> opinionByNode = new HashMap<>();
        if (effort != null) {
            for (WorkEffortPartyAssignment assignment : assignmentMapper.findByInstance(effort.getId())) {
                assignmentByNode.putIfAbsent(assignment.getNodeInstanceId(), assignment);
            }
            for (WorkEffortStatus record : statusMapper.findByInstance(effort.getId())) {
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
                    toTaskStatus(node, assignment),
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

        boolean canApprove = user != null
                && STATUS_PENDING.equals(order.getStatus())
                && user.getId().equals(order.getCurrentApproverId());
        boolean canWithdraw = user != null
                && STATUS_PENDING.equals(order.getStatus())
                && user.getId().equals(order.getApplicantId());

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

    private String toTaskStatus(WorkEffortNode node, WorkEffortPartyAssignment assignment) {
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

    private String displayName(SysUser user) {
        return StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
    }

    private record Approver(Long id, String name, String stepName) {
    }

    private record ItemDraft(String itemName, String description, BigDecimal quantity,
                             BigDecimal unitPrice, BigDecimal amount) {
    }
}
