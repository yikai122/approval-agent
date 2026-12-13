package com.approval.workflow.service;

import com.approval.common.BusinessException;
import com.approval.workflow.dto.FlowPackageRequest;
import com.approval.workflow.dto.WorkflowVersionSaveRequest;
import com.approval.workflow.dto.WorkflowVersionSaveRequest.ActivityRequest;
import com.approval.workflow.dto.WorkflowVersionSaveRequest.TransitionRequest;
import com.approval.workflow.dto.WorkflowVersionView;
import com.approval.workflow.entity.WorkflowActivity;
import com.approval.workflow.entity.WorkflowNode;
import com.approval.workflow.entity.WorkflowPackage;
import com.approval.workflow.entity.WorkflowProcess;
import com.approval.workflow.entity.WorkflowTransition;
import com.approval.workflow.mapper.WorkflowActivityMapper;
import com.approval.workflow.mapper.WorkflowNodeMapper;
import com.approval.workflow.mapper.WorkflowPackageMapper;
import com.approval.workflow.mapper.WorkflowProcessMapper;
import com.approval.workflow.mapper.WorkflowTransitionMapper;
import com.approval.workflow.validation.WorkflowDefinitionValidator;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 流程设计：创建模板、创建版本、保存草稿、发布。
 *
 * <p>保存与发布都会跑 {@link WorkflowDefinitionValidator}；发布后旧版本自动转为 DISABLED，
 * 实例发起时锁定版本，不受后续改动影响。
 */
@Service
@RequiredArgsConstructor
@Transactional
public class WorkflowDesignService {

    private static final String DRAFT = "DRAFT";
    private static final String PUBLISHED = "PUBLISHED";
    private static final String DISABLED = "DISABLED";

    private final WorkflowPackageMapper packageMapper;
    private final WorkflowProcessMapper processMapper;
    private final WorkflowActivityMapper activityMapper;
    private final WorkflowTransitionMapper transitionMapper;
    private final WorkflowNodeMapper nodeMapper;
    private final ObjectMapper objectMapper;

    public Long createPackage(FlowPackageRequest request) {
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        if (packageMapper.findByCode(code) != null) {
            throw new BusinessException("流程编码已存在：" + code);
        }
        WorkflowPackage pkg = new WorkflowPackage();
        pkg.setCode(code);
        pkg.setName(request.name().trim());
        pkg.setOrderType(request.orderType());
        pkg.setStatus(0);
        pkg.setDescription(request.description());
        pkg.setIsDeleted(false);
        packageMapper.insert(pkg);
        return pkg.getId();
    }

    public Long createVersion(Long flowId) {        WorkflowPackage pkg = packageMapper.selectById(flowId);
        if (pkg == null || Boolean.TRUE.equals(pkg.getIsDeleted())) {
            throw BusinessException.notFound("流程不存在");
        }
        WorkflowProcess process = new WorkflowProcess();
        process.setFlowId(flowId);
        process.setVersionNo(processMapper.maxVersionNo(flowId) + 1);
        process.setStatus(DRAFT);
        process.setStartNodeCode("SUBMIT");
        process.setDefinitionSnapshot("{}");
        process.setIsDeleted(false);
        processMapper.insert(process);
        return process.getId();
    }

    @Transactional(readOnly = true)
    public WorkflowVersionView versionDetail(Long versionId) {
        WorkflowProcess process = processMapper.selectById(versionId);
        if (process == null || Boolean.TRUE.equals(process.getIsDeleted())) {
            throw BusinessException.notFound("流程版本不存在");
        }
        List<WorkflowActivity> activities = activityMapper.findByVersion(versionId);
        Map<Long, String> codeById = new HashMap<>();
        List<WorkflowVersionView.ActivityView> activityViews = new ArrayList<>();
        for (WorkflowActivity activity : activities) {
            codeById.put(activity.getId(), activity.getNodeCode());
            activityViews.add(new WorkflowVersionView.ActivityView(activity.getNodeCode(),
                    activity.getNodeType(), activity.getName(), activity.getOrder(),
                    activity.getNodeId(), activity.getConfig()));
        }
        List<WorkflowVersionView.TransitionView> transitionViews = transitionMapper.findByVersion(versionId)
                .stream()
                .map(transition -> new WorkflowVersionView.TransitionView(
                        codeById.getOrDefault(transition.getFromNodeId(), "?"),
                        codeById.getOrDefault(transition.getToNodeId(), "?"),
                        transition.getConditionType(), transition.getConditionExpr(),
                        transition.getPriority()))
                .toList();
        return new WorkflowVersionView(process.getId(), process.getFlowId(), process.getVersionNo(),
                process.getStatus(), process.getStartNodeCode(), activityViews, transitionViews);
    }

    public void saveVersion(Long versionId, WorkflowVersionSaveRequest request) {
        WorkflowProcess process = requireDraft(versionId);
        List<TransitionRequest> transitions = request.transitions() == null
                ? List.of() : request.transitions();
        WorkflowDefinitionValidator.validate(request.startNodeCode(), request.activities(), transitions);
        validateNodeReferences(request.activities());

        transitionMapper.delete(Wrappers.<WorkflowTransition>lambdaQuery()
                .eq(WorkflowTransition::getFlowVersionId, versionId));
        activityMapper.delete(Wrappers.<WorkflowActivity>lambdaQuery()
                .eq(WorkflowActivity::getFlowVersionId, versionId));

        Map<String, Long> activityIds = new HashMap<>();
        int index = 0;
        for (ActivityRequest activity : request.activities()) {
            WorkflowActivity entity = new WorkflowActivity();
            entity.setFlowVersionId(versionId);
            entity.setNodeId(activity.nodeId());
            entity.setNodeCode(activity.nodeCode());
            entity.setNodeType(activity.nodeType());
            entity.setName(activity.name());
            entity.setOrder(activity.order() == null ? index : activity.order());
            entity.setConfig(StringUtils.hasText(activity.config()) ? activity.config() : "{}");
            entity.setIsDeleted(false);
            activityMapper.insert(entity);
            activityIds.put(activity.nodeCode(), entity.getId());
            index++;
        }

        for (TransitionRequest transition : transitions) {
            WorkflowTransition entity = new WorkflowTransition();
            entity.setFlowVersionId(versionId);
            entity.setFromNodeId(activityIds.get(transition.fromNodeCode()));
            entity.setToNodeId(activityIds.get(transition.toNodeCode()));
            entity.setConditionType(transition.conditionType());
            entity.setConditionExpr(transition.conditionExpr());
            entity.setPriority(transition.priority() == null ? 0 : transition.priority());
            entity.setIsDeleted(false);
            transitionMapper.insert(entity);
        }

        process.setStartNodeCode(request.startNodeCode());
        process.setDefinitionSnapshot(snapshot(request, transitions));
        process.setUpdatedTime(OffsetDateTime.now());
        processMapper.updateById(process);
    }

    public void publish(Long versionId) {
        WorkflowProcess process = requireDraft(versionId);
        validateStoredVersion(versionId);

        WorkflowProcess previous = processMapper.findPublished(process.getFlowId());
        if (previous != null && !previous.getId().equals(versionId)) {
            previous.setStatus(DISABLED);
            processMapper.updateById(previous);
        }
        process.setStatus(PUBLISHED);
        process.setPublishedAt(OffsetDateTime.now());
        processMapper.updateById(process);
    }

    private WorkflowProcess requireDraft(Long versionId) {
        WorkflowProcess process = processMapper.selectById(versionId);
        if (process == null || Boolean.TRUE.equals(process.getIsDeleted())) {
            throw BusinessException.notFound("流程版本不存在");
        }
        if (!DRAFT.equals(process.getStatus())) {
            throw new BusinessException("只有草稿版本可以修改，当前状态：" + process.getStatus());
        }
        return process;
    }

    private void validateNodeReferences(List<ActivityRequest> activities) {
        for (ActivityRequest activity : activities) {
            if (!"NODE".equals(activity.nodeType())) {
                continue;
            }
            WorkflowNode node = nodeMapper.selectById(activity.nodeId());
            if (node == null || Boolean.TRUE.equals(node.getIsDeleted())) {
                throw new BusinessException("节点库中没有该节点：" + activity.nodeId());
            }
        }
    }

    /**
     * 发布前按库里的实际数据再校验一遍，防止绕过保存接口写入非法定义。
     */
    private void validateStoredVersion(Long versionId) {
        List<WorkflowActivity> activities = activityMapper.findByVersion(versionId);
        List<WorkflowTransition> transitions = transitionMapper.findByVersion(versionId);
        Map<Long, String> codeById = new HashMap<>();
        List<ActivityRequest> activityRequests = new ArrayList<>();
        for (WorkflowActivity activity : activities) {
            codeById.put(activity.getId(), activity.getNodeCode());
            activityRequests.add(new ActivityRequest(activity.getNodeCode(), activity.getNodeType(),
                    activity.getName(), activity.getOrder(), activity.getNodeId(), activity.getConfig()));
        }
        List<TransitionRequest> transitionRequests = new ArrayList<>();
        for (WorkflowTransition transition : transitions) {
            transitionRequests.add(new TransitionRequest(
                    codeById.getOrDefault(transition.getFromNodeId(), "?"),
                    codeById.getOrDefault(transition.getToNodeId(), "?"),
                    transition.getConditionType(), transition.getConditionExpr(),
                    transition.getPriority()));
        }
        WorkflowProcess process = processMapper.selectById(versionId);
        WorkflowDefinitionValidator.validate(process.getStartNodeCode(), activityRequests, transitionRequests);
    }

    private String snapshot(WorkflowVersionSaveRequest request, List<TransitionRequest> transitions) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "startNodeCode", request.startNodeCode(),
                    "activities", request.activities(),
                    "transitions", transitions));
        } catch (Exception e) {
            throw new BusinessException("流程定义快照序列化失败");
        }
    }
}
