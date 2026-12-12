package com.approval.approval.service;

import com.approval.approval.dto.ApprovalCreateRequest;
import com.approval.approval.dto.ApprovalLineRequest;
import com.approval.approval.dto.ApprovalLineView;
import com.approval.approval.dto.ApprovalStepView;
import com.approval.approval.dto.ApprovalView;
import com.approval.approval.entity.ApprovalActionRecord;
import com.approval.approval.entity.ApprovalInstance;
import com.approval.approval.entity.ApprovalNodeInstance;
import com.approval.approval.entity.ApprovalRequest;
import com.approval.approval.entity.ApprovalRequestLine;
import com.approval.approval.entity.ApprovalRequestRevision;
import com.approval.approval.entity.ApprovalTask;
import com.approval.approval.mapper.ApprovalActionRecordMapper;
import com.approval.approval.mapper.ApprovalInstanceMapper;
import com.approval.approval.mapper.ApprovalNodeInstanceMapper;
import com.approval.approval.mapper.ApprovalRequestLineMapper;
import com.approval.approval.mapper.ApprovalRequestMapper;
import com.approval.approval.mapper.ApprovalRequestRevisionMapper;
import com.approval.approval.mapper.ApprovalTaskMapper;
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
public class ApprovalService {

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

    private final ApprovalRequestMapper requestMapper;
    private final ApprovalRequestRevisionMapper revisionMapper;
    private final ApprovalRequestLineMapper lineMapper;
    private final ApprovalInstanceMapper instanceMapper;
    private final ApprovalNodeInstanceMapper nodeMapper;
    private final ApprovalTaskMapper taskMapper;
    private final ApprovalActionRecordMapper actionMapper;
    private final SysUserMapper userMapper;
    private final SysDepartmentMapper departmentMapper;

    @Transactional
    public Long create(LoginUser applicant, ApprovalCreateRequest body) {
        SysUser user = userMapper.selectById(applicant.getId());
        if (user == null) {
            throw BusinessException.notFound("申请人不存在");
        }
        SysDepartment department = user.getDepartmentId() == null
                ? null : departmentMapper.selectById(user.getDepartmentId());

        List<Approver> chain = resolveChain(user, department);
        if (chain.isEmpty()) {
            throw new BusinessException("没有可用的审批人，请先配置部门主管或管理员");
        }

        String requestType = toRequestType(body.category());
        OffsetDateTime now = OffsetDateTime.now();

        ApprovalRequest request = new ApprovalRequest();
        request.setRequestNo(nextRequestNo());
        request.setRequestType(requestType);
        request.setDocumentStatus(DOC_SUBMITTED);
        request.setStatus(STATUS_PENDING);
        request.setApplicantUserId(user.getId());
        request.setApplicantName(displayName(user));
        request.setDepartmentId(department == null ? null : department.getId());
        request.setDepartmentName(department == null ? null : department.getName());
        request.setCurrentStep(1);
        request.setTotalSteps(chain.size());
        request.setCurrentApproverId(chain.get(0).id());
        request.setSubmittedAt(now);
        requestMapper.insert(request);

        List<LineDraft> drafts = normalizeLines(body);
        BigDecimal total = drafts.stream()
                .map(LineDraft::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        ApprovalRequestRevision revision = new ApprovalRequestRevision();
        revision.setRequestId(request.getId());
        revision.setRevisionNo(1);
        revision.setApplicantDeptId(department == null ? null : department.getId());
        revision.setTitle(body.title());
        revision.setInvoiceNo(body.invoiceNo());
        revision.setCurrency("CNY");
        revision.setTotalAmount(total);
        revision.setReason(body.content());
        revision.setIsSynthetic(true);
        revision.setSubmittedAt(now);
        revisionMapper.insert(revision);

        int lineNo = 1;
        for (LineDraft draft : drafts) {
            ApprovalRequestLine line = new ApprovalRequestLine();
            line.setRequestRevisionId(revision.getId());
            line.setLineNo(lineNo++);
            line.setLineType("PURCHASE".equals(requestType) ? "PURCHASE_ITEM" : "EXPENSE_ITEM");
            line.setItemName(draft.itemName());
            line.setDescription(draft.description());
            line.setQuantity(draft.quantity());
            line.setUnitPrice(draft.unitPrice());
            line.setAmount(draft.amount());
            lineMapper.insert(line);
        }

        request.setCurrentRevisionId(revision.getId());
        requestMapper.updateById(request);

        ApprovalInstance instance = new ApprovalInstance();
        instance.setRequestId(request.getId());
        instance.setFlowCode("EXPENSE_REIMBURSEMENT".equals(requestType)
                ? "EXPENSE_DEFAULT" : "PURCHASE_DEFAULT");
        instance.setFlowVersionNo(1);
        instance.setCurrentState(STATUS_PENDING);
        instance.setCurrentRequestRevisionId(revision.getId());
        instance.setStateVersion(0);
        instance.setRoundNo(1);
        instance.setStartedAt(now);
        instanceMapper.insert(instance);

        ApprovalNodeInstance firstNode = null;
        int stepNo = 1;
        for (Approver approver : chain) {
            ApprovalNodeInstance node = new ApprovalNodeInstance();
            node.setInstanceId(instance.getId());
            node.setNodeCode("STEP_" + stepNo);
            node.setNodeType("MANUAL_APPROVAL");
            node.setNodeName(approver.stepName());
            node.setRequestRevisionId(revision.getId());
            node.setRoundNo(1);
            node.setCompletionMode("ANY");
            node.setState(stepNo == 1 ? NODE_RUNNING : NODE_WAITING);
            if (stepNo == 1) {
                node.setStartedAt(now);
                firstNode = node;
            }
            nodeMapper.insert(node);

            ApprovalTask task = new ApprovalTask();
            task.setInstanceId(instance.getId());
            task.setNodeInstanceId(node.getId());
            task.setRequestRevisionId(revision.getId());
            task.setCreationReason("BASELINE_FALLBACK");
            task.setHandoffSummary("部门主管→管理员两级审批");
            task.setRoundNo(1);
            task.setAssigneeUserId(approver.id());
            task.setAssigneeName(approver.name());
            task.setAssigneeSnapshot("{}");
            task.setStatus(TASK_PENDING);
            task.setActionVersion(0);
            taskMapper.insert(task);
            stepNo++;
        }

        instance.setCurrentNodeInstanceId(firstNode == null ? null : firstNode.getId());
        instance.setCurrentNodeCode(firstNode == null ? null : firstNode.getNodeCode());
        instanceMapper.updateById(instance);

        recordAction(instance, firstNode, null, "USER", user.getId(), "SUBMIT", null, null, STATUS_PENDING);
        return request.getId();
    }

    public PageResult<ApprovalView> pageMine(Long applicantId, long pageNo, long pageSize, String status) {
        LambdaQueryWrapper<ApprovalRequest> wrapper = Wrappers.lambdaQuery(ApprovalRequest.class)
                .eq(ApprovalRequest::getApplicantUserId, applicantId)
                .eq(StringUtils.hasText(status), ApprovalRequest::getStatus, status)
                .orderByDesc(ApprovalRequest::getId);
        return page(wrapper, pageNo, pageSize);
    }

    public PageResult<ApprovalView> pageTodo(Long approverId, long pageNo, long pageSize) {
        LambdaQueryWrapper<ApprovalRequest> wrapper = Wrappers.lambdaQuery(ApprovalRequest.class)
                .eq(ApprovalRequest::getStatus, STATUS_PENDING)
                .eq(ApprovalRequest::getCurrentApproverId, approverId)
                .orderByAsc(ApprovalRequest::getSubmittedAt);
        return page(wrapper, pageNo, pageSize);
    }

    public ApprovalView get(Long id, LoginUser user) {
        ApprovalRequest request = require(id);
        ApprovalInstance instance = instanceMapper.findByRequestId(id);
        List<ApprovalNodeInstance> nodes = instance == null ? List.of() : nodeMapper.findByInstance(instance.getId());
        assertVisible(request, nodes, user);
        ApprovalRequestRevision revision = currentRevision(request);
        List<ApprovalRequestLine> lines = revision == null
                ? List.of() : lineMapper.findByRevision(revision.getId());
        return toView(request, revision, lines, nodes, instance, user);
    }

    @Transactional
    public void approve(Long id, LoginUser user, String comment) {
        ApprovalRequest request = requirePending(id);
        ApprovalInstance instance = requireInstance(id);
        ApprovalNodeInstance node = currentNode(instance);
        ApprovalTask task = requireTask(node, user);

        OffsetDateTime now = OffsetDateTime.now();
        completeTask(task, now);
        node.setState(NODE_COMPLETED);
        node.setFinishedAt(now);
        nodeMapper.updateById(node);

        ApprovalNodeInstance next = nextWaitingNode(instance.getId(), node.getId());
        request.setCurrentApproverId(next == null ? null : firstAssignee(next.getId()));
        if (next == null) {
            finishRequest(request, instance, STATUS_APPROVED, "FINAL_APPROVED", now);
        } else {
            next.setState(NODE_RUNNING);
            next.setStartedAt(now);
            nodeMapper.updateById(next);
            instance.setCurrentNodeInstanceId(next.getId());
            instance.setCurrentNodeCode(next.getNodeCode());
            instanceMapper.updateById(instance);
            request.setStatus(STATUS_PENDING);
            request.setCurrentStep(stepNo(instance.getId(), next.getId()));
        }
        requestMapper.updateById(request);
        recordAction(instance, node, task, "USER", user.getId(), "APPROVE", comment,
                STATUS_PENDING, STATUS_PENDING);
    }

    @Transactional
    public void reject(Long id, LoginUser user, String comment) {
        if (!StringUtils.hasText(comment)) {
            throw new BusinessException("驳回必须填写意见");
        }
        ApprovalRequest request = requirePending(id);
        ApprovalInstance instance = requireInstance(id);
        ApprovalNodeInstance node = currentNode(instance);
        ApprovalTask task = requireTask(node, user);

        OffsetDateTime now = OffsetDateTime.now();
        completeTask(task, now);
        node.setState(NODE_FAILED);
        node.setFinishedAt(now);
        nodeMapper.updateById(node);

        skipRemainingNodes(instance.getId());
        finishRequest(request, instance, STATUS_REJECTED, "FINAL_REJECTED", now);
        recordAction(instance, node, task, "USER", user.getId(), "REJECT", comment,
                STATUS_PENDING, STATUS_REJECTED);
    }

    @Transactional
    public void withdraw(Long id, LoginUser user) {
        ApprovalRequest request = requirePending(id);
        if (!request.getApplicantUserId().equals(user.getId())) {
            throw BusinessException.forbidden("只有申请人可以撤回");
        }
        ApprovalInstance instance = requireInstance(id);
        skipRemainingNodes(instance.getId());
        closeRemainingTasks(instance.getId());
        finishRequest(request, instance, STATUS_WITHDRAWN, "APPLICANT_CANCELED", OffsetDateTime.now());
        recordAction(instance, currentNode(instance), null, "USER", user.getId(), "WITHDRAW", null,
                STATUS_PENDING, STATUS_WITHDRAWN);
    }

    private PageResult<ApprovalView> page(LambdaQueryWrapper<ApprovalRequest> wrapper, long pageNo, long pageSize) {
        IPage<ApprovalRequest> result = requestMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        List<Long> requestIds = result.getRecords().stream().map(ApprovalRequest::getId).toList();
        Map<Long, ApprovalRequestRevision> revisions = loadRevisions(requestIds);

        List<ApprovalView> records = result.getRecords().stream()
                .map(request -> toView(request, revisions.get(request.getId()), List.of(), List.of(), null, null))
                .toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    private Map<Long, ApprovalRequestRevision> loadRevisions(List<Long> requestIds) {
        if (requestIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, ApprovalRequestRevision> result = new HashMap<>();
        revisionMapper.selectList(Wrappers.lambdaQuery(ApprovalRequestRevision.class)
                        .in(ApprovalRequestRevision::getRequestId, requestIds)
                        .orderByDesc(ApprovalRequestRevision::getRevisionNo))
                .forEach(revision -> result.putIfAbsent(revision.getRequestId(), revision));
        return result;
    }

    private ApprovalNodeInstance currentNode(ApprovalInstance instance) {
        if (instance.getCurrentNodeInstanceId() == null) {
            throw new BusinessException("流程实例没有当前节点");
        }
        ApprovalNodeInstance node = nodeMapper.selectById(instance.getCurrentNodeInstanceId());
        if (node == null) {
            throw new BusinessException("当前节点不存在");
        }
        return node;
    }

    private ApprovalTask requireTask(ApprovalNodeInstance node, LoginUser user) {
        ApprovalTask task = taskMapper.findPending(node.getId(), user.getId());
        if (task == null) {
            throw BusinessException.forbidden("当前步骤不是由你审批");
        }
        return task;
    }

    private ApprovalNodeInstance nextWaitingNode(Long instanceId, Long currentNodeId) {
        List<ApprovalNodeInstance> nodes = nodeMapper.findByInstance(instanceId);
        boolean after = false;
        for (ApprovalNodeInstance node : nodes) {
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
        List<ApprovalTask> tasks = taskMapper.findByNode(nodeInstanceId);
        return tasks.isEmpty() ? null : tasks.get(0).getAssigneeUserId();
    }

    private int stepNo(Long instanceId, Long nodeInstanceId) {
        List<ApprovalNodeInstance> nodes = nodeMapper.findByInstance(instanceId);
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).getId().equals(nodeInstanceId)) {
                return i + 1;
            }
        }
        return 1;
    }

    private void completeTask(ApprovalTask task, OffsetDateTime now) {
        task.setStatus(TASK_DONE);
        task.setCompletedAt(now);
        task.setActionVersion(task.getActionVersion() == null ? 1 : task.getActionVersion() + 1);
        taskMapper.updateById(task);
    }

    private void skipRemainingNodes(Long instanceId) {
        for (ApprovalNodeInstance node : nodeMapper.findByInstance(instanceId)) {
            if (NODE_WAITING.equals(node.getState()) || NODE_RUNNING.equals(node.getState())) {
                node.setState(NODE_SKIPPED);
                node.setFinishedAt(OffsetDateTime.now());
                nodeMapper.updateById(node);
            }
        }
    }

    private void closeRemainingTasks(Long instanceId) {
        for (ApprovalTask task : taskMapper.findByInstance(instanceId)) {
            if (TASK_PENDING.equals(task.getStatus())) {
                task.setStatus(TASK_CLOSED);
                task.setCloseReason("INSTANCE_CANCELED");
                task.setCompletedAt(OffsetDateTime.now());
                taskMapper.updateById(task);
            }
        }
    }

    private void finishRequest(ApprovalRequest request, ApprovalInstance instance, String status,
                               String terminalReason, OffsetDateTime now) {
        request.setStatus(status);
        request.setFinishedAt(now);
        request.setCurrentApproverId(null);
        requestMapper.updateById(request);
        instance.setCurrentState(status);
        instance.setTerminalReason(terminalReason);
        instance.setClosedAt(now);
        instanceMapper.updateById(instance);
    }

    private void recordAction(ApprovalInstance instance, ApprovalNodeInstance node, ApprovalTask task,
                              String actorType, Long operatorId, String actionType, String opinion,
                              String fromState, String toState) {
        if (instance == null) {
            return;
        }
        ApprovalActionRecord record = new ApprovalActionRecord();
        record.setInstanceId(instance.getId());
        record.setNodeInstanceId(node == null ? null : node.getId());
        record.setTaskId(task == null ? null : task.getId());
        record.setRequestRevisionId(instance.getCurrentRequestRevisionId());
        record.setActorType(actorType);
        record.setActorId(operatorId == null ? null : String.valueOf(operatorId));
        record.setOperatorUserId(operatorId);
        record.setActionType(actionType);
        record.setOpinion(opinion);
        record.setFromState(fromState);
        record.setToState(toState);
        record.setIdempotencyKey(UUID.randomUUID().toString());
        actionMapper.insert(record);
    }

    private List<LineDraft> normalizeLines(ApprovalCreateRequest body) {
        if (body.lines() != null && !body.lines().isEmpty()) {
            List<LineDraft> drafts = new ArrayList<>();
            for (ApprovalLineRequest line : body.lines()) {
                BigDecimal quantity = line.quantity();
                BigDecimal unitPrice = line.unitPrice();
                BigDecimal amount = quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
                drafts.add(new LineDraft(line.itemName(), line.description(), quantity, unitPrice, amount));
            }
            return drafts;
        }
        BigDecimal amount = body.amount() == null ? BigDecimal.ZERO : body.amount();
        return List.of(new LineDraft(body.title(), null, BigDecimal.ONE, amount,
                amount.setScale(2, RoundingMode.HALF_UP)));
    }

    private String nextRequestNo() {
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        return "AP" + OffsetDateTime.now().format(NO_FORMAT) + suffix;
    }

    private String toRequestType(String category) {
        return "EXPENSE".equalsIgnoreCase(category) ? "EXPENSE_REIMBURSEMENT" : "PURCHASE";
    }

    private ApprovalRequestRevision currentRevision(ApprovalRequest request) {
        if (request.getCurrentRevisionId() != null) {
            ApprovalRequestRevision revision = revisionMapper.selectById(request.getCurrentRevisionId());
            if (revision != null) {
                return revision;
            }
        }
        return revisionMapper.findLatest(request.getId());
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

    private ApprovalRequest require(Long id) {
        ApprovalRequest request = requestMapper.selectById(id);
        if (request == null) {
            throw BusinessException.notFound("审批单不存在");
        }
        return request;
    }

    private ApprovalRequest requirePending(Long id) {
        ApprovalRequest request = require(id);
        if (!STATUS_PENDING.equals(request.getStatus())) {
            throw new BusinessException("该审批单已结束，不能操作");
        }
        return request;
    }

    private ApprovalInstance requireInstance(Long requestId) {
        ApprovalInstance instance = instanceMapper.findByRequestId(requestId);
        if (instance == null) {
            throw new BusinessException("流程实例缺失");
        }
        return instance;
    }

    private void assertVisible(ApprovalRequest request, List<ApprovalNodeInstance> nodes, LoginUser user) {
        boolean applicant = request.getApplicantUserId().equals(user.getId());
        boolean approver = nodes.stream()
                .flatMap(node -> taskMapper.findByNode(node.getId()).stream())
                .anyMatch(task -> task.getAssigneeUserId().equals(user.getId()));
        boolean admin = user.getRoles().contains("ADMIN");
        if (!applicant && !approver && !admin) {
            throw BusinessException.forbidden("无权查看该审批单");
        }
    }

    private ApprovalView toView(ApprovalRequest request, ApprovalRequestRevision revision,
                                List<ApprovalRequestLine> lines, List<ApprovalNodeInstance> nodes,
                                ApprovalInstance instance, LoginUser user) {
        Map<Long, ApprovalTask> taskByNode = new HashMap<>();
        Map<Long, String> opinionByNode = new HashMap<>();
        if (instance != null) {
            for (ApprovalTask task : taskMapper.findByInstance(instance.getId())) {
                taskByNode.putIfAbsent(task.getNodeInstanceId(), task);
            }
            for (ApprovalActionRecord record : actionMapper.findByInstance(instance.getId())) {
                if (record.getNodeInstanceId() != null && record.getOpinion() != null) {
                    opinionByNode.put(record.getNodeInstanceId(), record.getOpinion());
                }
            }
        }

        List<ApprovalStepView> stepViews = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            ApprovalNodeInstance node = nodes.get(i);
            ApprovalTask task = taskByNode.get(node.getId());
            stepViews.add(new ApprovalStepView(
                    i + 1,
                    node.getNodeName(),
                    task == null ? null : task.getAssigneeUserId(),
                    task == null ? null : task.getAssigneeName(),
                    toStepStatus(node, task),
                    opinionByNode.get(node.getId()),
                    node.getFinishedAt()));
        }

        List<ApprovalLineView> lineViews = lines.stream()
                .map(line -> new ApprovalLineView(line.getLineNo(), line.getItemName(),
                        line.getDescription(), line.getQuantity(), line.getUnitPrice(), line.getAmount()))
                .toList();

        String currentApproverName = stepViews.stream()
                .filter(step -> step.stepNo().equals(request.getCurrentStep()))
                .map(ApprovalStepView::approverName)
                .findFirst()
                .orElse(null);

        boolean canApprove = user != null
                && STATUS_PENDING.equals(request.getStatus())
                && user.getId().equals(request.getCurrentApproverId());
        boolean canWithdraw = user != null
                && STATUS_PENDING.equals(request.getStatus())
                && user.getId().equals(request.getApplicantUserId());

        return new ApprovalView(
                request.getId(),
                request.getRequestNo(),
                revision == null ? null : revision.getTitle(),
                request.getRequestType(),
                revision == null ? null : revision.getReason(),
                revision == null ? null : revision.getTotalAmount(),
                request.getStatus(),
                request.getDocumentStatus(),
                request.getApplicantUserId(),
                request.getApplicantName(),
                request.getDepartmentId(),
                request.getDepartmentName(),
                request.getCurrentStep(),
                request.getTotalSteps(),
                request.getCurrentApproverId(),
                currentApproverName,
                request.getSubmittedAt(),
                request.getFinishedAt(),
                canApprove,
                canWithdraw,
                lineViews,
                stepViews);
    }

    private String toStepStatus(ApprovalNodeInstance node, ApprovalTask task) {
        if (NODE_COMPLETED.equals(node.getState())) {
            return "APPROVED";
        }
        if (NODE_FAILED.equals(node.getState())) {
            return "REJECTED";
        }
        if (NODE_SKIPPED.equals(node.getState()) || (task != null && TASK_CLOSED.equals(task.getStatus()))) {
            return "SKIPPED";
        }
        return "PENDING";
    }

    private String displayName(SysUser user) {
        return StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
    }

    private record Approver(Long id, String name, String stepName) {
    }

    private record LineDraft(String itemName, String description, BigDecimal quantity,
                             BigDecimal unitPrice, BigDecimal amount) {
    }
}
