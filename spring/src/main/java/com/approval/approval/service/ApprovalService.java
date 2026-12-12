package com.approval.approval.service;

import com.approval.approval.dto.ApprovalCreateRequest;
import com.approval.approval.dto.ApprovalLineRequest;
import com.approval.approval.dto.ApprovalLineView;
import com.approval.approval.dto.ApprovalStepView;
import com.approval.approval.dto.ApprovalView;
import com.approval.approval.entity.ApprovalRequest;
import com.approval.approval.entity.ApprovalRequestLine;
import com.approval.approval.entity.ApprovalRequestRevision;
import com.approval.approval.entity.ApprovalStep;
import com.approval.approval.mapper.ApprovalRequestLineMapper;
import com.approval.approval.mapper.ApprovalRequestMapper;
import com.approval.approval.mapper.ApprovalRequestRevisionMapper;
import com.approval.approval.mapper.ApprovalStepMapper;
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
    private static final String STEP_PENDING = "PENDING";
    private static final String STEP_APPROVED = "APPROVED";
    private static final String STEP_REJECTED = "REJECTED";
    private static final String STEP_SKIPPED = "SKIPPED";

    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final ApprovalRequestMapper requestMapper;
    private final ApprovalRequestRevisionMapper revisionMapper;
    private final ApprovalRequestLineMapper lineMapper;
    private final ApprovalStepMapper stepMapper;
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

        int stepNo = 1;
        for (Approver approver : chain) {
            ApprovalStep step = new ApprovalStep();
            step.setRequestId(request.getId());
            step.setStepNo(stepNo++);
            step.setStepName(approver.stepName());
            step.setApproverId(approver.id());
            step.setApproverName(approver.name());
            step.setStatus(STEP_PENDING);
            stepMapper.insert(step);
        }
        return request.getId();
    }

    public PageResult<ApprovalView> pageMine(Long applicantId, long pageNo, long pageSize, String status) {
        LambdaQueryWrapper<ApprovalRequest> wrapper = Wrappers.lambdaQuery(ApprovalRequest.class)
                .eq(ApprovalRequest::getApplicantUserId, applicantId)
                .eq(StringUtils.hasText(status), ApprovalRequest::getStatus, status)
                .orderByDesc(ApprovalRequest::getId);
        return page(wrapper, pageNo, pageSize, applicantId);
    }

    public PageResult<ApprovalView> pageTodo(Long approverId, long pageNo, long pageSize) {
        LambdaQueryWrapper<ApprovalRequest> wrapper = Wrappers.lambdaQuery(ApprovalRequest.class)
                .eq(ApprovalRequest::getStatus, STATUS_PENDING)
                .eq(ApprovalRequest::getCurrentApproverId, approverId)
                .orderByAsc(ApprovalRequest::getSubmittedAt);
        return page(wrapper, pageNo, pageSize, approverId);
    }

    public ApprovalView get(Long id, LoginUser user) {
        ApprovalRequest request = require(id);
        List<ApprovalStep> steps = stepMapper.findByRequest(id);
        assertVisible(request, steps, user);
        ApprovalRequestRevision revision = currentRevision(request);
        List<ApprovalRequestLine> lines = revision == null
                ? List.of() : lineMapper.findByRevision(revision.getId());
        return toView(request, revision, lines, steps, user);
    }

    @Transactional
    public void approve(Long id, LoginUser user, String comment) {
        ApprovalRequest request = requirePending(id);
        ApprovalStep step = requireCurrentStep(request, user);
        step.setStatus(STEP_APPROVED);
        step.setComment(comment);
        step.setDecidedAt(OffsetDateTime.now());
        stepMapper.updateById(step);

        ApprovalStep next = stepMapper.findNextPending(id);
        if (next == null) {
            request.setStatus(STATUS_APPROVED);
            request.setFinishedAt(OffsetDateTime.now());
            request.setCurrentApproverId(null);
        } else {
            request.setCurrentStep(next.getStepNo());
            request.setCurrentApproverId(next.getApproverId());
        }
        requestMapper.updateById(request);
    }

    @Transactional
    public void reject(Long id, LoginUser user, String comment) {
        if (!StringUtils.hasText(comment)) {
            throw new BusinessException("驳回必须填写意见");
        }
        ApprovalRequest request = requirePending(id);
        ApprovalStep step = requireCurrentStep(request, user);
        step.setStatus(STEP_REJECTED);
        step.setComment(comment);
        step.setDecidedAt(OffsetDateTime.now());
        stepMapper.updateById(step);

        skipRemaining(id);
        request.setStatus(STATUS_REJECTED);
        request.setFinishedAt(OffsetDateTime.now());
        request.setCurrentApproverId(null);
        requestMapper.updateById(request);
    }

    @Transactional
    public void withdraw(Long id, LoginUser user) {
        ApprovalRequest request = requirePending(id);
        if (!request.getApplicantUserId().equals(user.getId())) {
            throw BusinessException.forbidden("只有申请人可以撤回");
        }
        skipRemaining(id);
        request.setStatus(STATUS_WITHDRAWN);
        request.setFinishedAt(OffsetDateTime.now());
        request.setCurrentApproverId(null);
        requestMapper.updateById(request);
    }

    private PageResult<ApprovalView> page(LambdaQueryWrapper<ApprovalRequest> wrapper, long pageNo,
                                          long pageSize, Long userId) {
        IPage<ApprovalRequest> result = requestMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        List<Long> requestIds = result.getRecords().stream().map(ApprovalRequest::getId).toList();
        Map<Long, ApprovalRequestRevision> revisions = loadRevisions(requestIds);

        List<ApprovalView> records = result.getRecords().stream()
                .map(request -> toView(request, revisions.get(request.getId()), List.of(), List.of(), null))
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

    private ApprovalStep requireCurrentStep(ApprovalRequest request, LoginUser user) {
        if (!user.getId().equals(request.getCurrentApproverId())) {
            throw BusinessException.forbidden("当前步骤不是由你审批");
        }
        ApprovalStep step = stepMapper.findByRequest(request.getId()).stream()
                .filter(item -> item.getStepNo().equals(request.getCurrentStep()))
                .findFirst()
                .orElseThrow(() -> new BusinessException("审批步骤缺失"));
        if (!STEP_PENDING.equals(step.getStatus())) {
            throw new BusinessException("当前步骤已处理");
        }
        return step;
    }

    private void skipRemaining(Long requestId) {
        stepMapper.findByRequest(requestId).stream()
                .filter(step -> STEP_PENDING.equals(step.getStatus()))
                .forEach(step -> {
                    step.setStatus(STEP_SKIPPED);
                    step.setDecidedAt(OffsetDateTime.now());
                    stepMapper.updateById(step);
                });
    }

    private void assertVisible(ApprovalRequest request, List<ApprovalStep> steps, LoginUser user) {
        boolean applicant = request.getApplicantUserId().equals(user.getId());
        boolean approver = steps.stream().anyMatch(step -> step.getApproverId().equals(user.getId()));
        boolean admin = user.getRoles().contains("ADMIN");
        if (!applicant && !approver && !admin) {
            throw BusinessException.forbidden("无权查看该审批单");
        }
    }

    private ApprovalView toView(ApprovalRequest request, ApprovalRequestRevision revision,
                                List<ApprovalRequestLine> lines, List<ApprovalStep> steps, LoginUser user) {
        List<ApprovalStepView> stepViews = steps.stream()
                .map(step -> new ApprovalStepView(step.getStepNo(), step.getStepName(),
                        step.getApproverId(), step.getApproverName(), step.getStatus(),
                        step.getComment(), step.getDecidedAt()))
                .toList();

        List<ApprovalLineView> lineViews = lines.stream()
                .map(line -> new ApprovalLineView(line.getLineNo(), line.getItemName(),
                        line.getDescription(), line.getQuantity(), line.getUnitPrice(), line.getAmount()))
                .toList();

        String currentApproverName = steps.stream()
                .filter(step -> step.getStepNo().equals(request.getCurrentStep()))
                .map(ApprovalStep::getApproverName)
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

    private String displayName(SysUser user) {
        return StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
    }

    private record Approver(Long id, String name, String stepName) {
    }

    private record LineDraft(String itemName, String description, BigDecimal quantity,
                             BigDecimal unitPrice, BigDecimal amount) {
    }
}
