package com.approval.workflow.service;

import com.approval.common.BusinessException;
import com.approval.system.entity.SysDepartment;
import com.approval.system.entity.SysRole;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysUserMapper;
import com.approval.workflow.dto.WorkflowAssigneeView;
import com.approval.workflow.dto.WorkflowDetailView;
import com.approval.workflow.dto.WorkflowNodeView;
import com.approval.workflow.dto.WorkflowSummaryView;
import com.approval.workflow.entity.WorkflowActivity;
import com.approval.workflow.entity.WorkflowNode;
import com.approval.workflow.entity.WorkflowNodeParticipant;
import com.approval.workflow.entity.WorkflowPackage;
import com.approval.workflow.entity.WorkflowProcess;
import com.approval.workflow.mapper.WorkflowActivityMapper;
import com.approval.workflow.mapper.WorkflowNodeMapper;
import com.approval.workflow.mapper.WorkflowNodeParticipantMapper;
import com.approval.workflow.mapper.WorkflowPackageMapper;
import com.approval.workflow.mapper.WorkflowProcessMapper;
import com.approval.workflow.mapper.WorkflowTransitionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 流程定义层：流程模板、版本、节点与审批人解析。
 *
 * <p>节点从节点库引用：{@code workflow_activity.node_id → workflow_node}；
 * 人工节点的办理人来自 {@code workflow_node_participant}，解析结果按人展开，
 * 每个用户生成一条独立任务（或签）。
 */
@Service
@RequiredArgsConstructor
public class WorkflowDefinitionService {

    private static final String NODE_LIBRARY = "NODE";

    private final WorkflowPackageMapper packageMapper;
    private final WorkflowProcessMapper processMapper;
    private final WorkflowActivityMapper activityMapper;
    private final WorkflowTransitionMapper transitionMapper;
    private final WorkflowNodeMapper nodeMapper;
    private final WorkflowNodeParticipantMapper nodeParticipantMapper;
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysDepartmentMapper departmentMapper;

    public List<WorkflowSummaryView> list() {
        List<WorkflowPackage> packages = packageMapper.selectList(null);
        return packages.stream().map(pkg -> {
            WorkflowProcess process = processMapper.findPublished(pkg.getId());
            int nodeCount = process == null ? 0
                    : activityMapper.findByVersion(process.getId()).size();
            return new WorkflowSummaryView(pkg.getId(), pkg.getCode(), pkg.getName(),
                    pkg.getOrderType(), pkg.getStatus(), pkg.getDescription(),
                    process == null ? null : process.getVersionNo(),
                    process == null ? null : process.getPublishedAt(),
                    nodeCount);
        }).toList();
    }

    public WorkflowDetailView detail(Long id) {
        WorkflowPackage pkg = packageMapper.selectById(id);
        if (pkg == null) {
            throw BusinessException.notFound("流程定义不存在");
        }
        WorkflowProcess process = processMapper.findPublished(pkg.getId());
        List<WorkflowActivity> activities = process == null
                ? List.of() : activityMapper.findByVersion(process.getId());
        Map<Long, String> nodeCodeById = activities.stream()
                .collect(Collectors.toMap(WorkflowActivity::getId, WorkflowActivity::getNodeCode));

        List<WorkflowNodeView> nodes = activities.stream().map(activity -> {
            List<WorkflowAssigneeView> assignees = assigneesOf(activity);
            return new WorkflowNodeView(activity.getNodeCode(), activity.getNodeType(),
                    activity.getName(), activity.getOrder(), assignees);
        }).toList();

        List<WorkflowDetailView.WorkflowTransitionView> transitions = process == null
                ? List.of()
                : transitionMapper.findByVersion(process.getId()).stream()
                .map(t -> new WorkflowDetailView.WorkflowTransitionView(
                        nodeCodeById.getOrDefault(t.getFromNodeId(), "?"),
                        nodeCodeById.getOrDefault(t.getToNodeId(), "?"),
                        t.getConditionType(), t.getPriority()))
                .toList();

        return new WorkflowDetailView(pkg.getId(), pkg.getCode(), pkg.getName(),
                pkg.getOrderType(), pkg.getStatus(), pkg.getDescription(),
                process == null ? null : process.getVersionNo(),
                process == null ? null : process.getStatus(),
                process == null ? null : process.getPublishedAt(),
                nodes, transitions);
    }

    private List<WorkflowAssigneeView> assigneesOf(WorkflowActivity activity) {
        if (!NODE_LIBRARY.equals(activity.getNodeType()) || activity.getNodeId() == null) {
            return List.of();
        }
        WorkflowNode node = nodeMapper.selectById(activity.getNodeId());
        if (node == null) {
            return List.of();
        }
        return nodeParticipantMapper.findByNode(node.getId()).stream()
                .map(this::toAssigneeView)
                .toList();
    }

    /**
     * 按单据类型解析当前发布的版本与人工审批链。
     */
    public ResolvedFlow resolve(String orderType, SysUser applicant) {
        WorkflowPackage pkg = packageMapper.findActiveByOrderType(orderType);
        if (pkg == null) {
            throw new BusinessException("没有启用中的流程定义： " + orderType);
        }
        WorkflowProcess process = processMapper.findPublished(pkg.getId());
        if (process == null) {
            throw new BusinessException("流程定义没有已发布版本： " + pkg.getCode());
        }
        List<WorkflowActivity> activities = activityMapper.findByVersion(process.getId());

        List<ResolvedNode> nodes = new ArrayList<>();
        for (WorkflowActivity activity : activities) {
            if (!NODE_LIBRARY.equals(activity.getNodeType())) {
                continue;
            }
            if (activity.getNodeId() == null) {
                throw new BusinessException("流程节点未绑定节点库：" + activity.getName());
            }
            WorkflowNode node = nodeMapper.selectById(activity.getNodeId());
            if (node == null) {
                throw new BusinessException("流程节点引用的节点不存在：" + activity.getName());
            }
            if (!WorkflowNode.EXECUTOR_MANUAL.equals(node.getExecutorType())) {
                continue;
            }
            List<SysUser> approvers = resolveApprovers(node, applicant);
            if (approvers.isEmpty()) {
                throw new BusinessException("流程节点未解析到可用审批人：" + node.getName());
            }
            nodes.add(new ResolvedNode(activity.getNodeCode(), activity.getName(),
                    activity.getId(), approvers));
        }
        if (nodes.isEmpty()) {
            throw new BusinessException("流程定义缺少人工审批节点");
        }
        return new ResolvedFlow(process.getId(), pkg.getCode(), process.getVersionNo(),
                process.getDefinitionSnapshot(), nodes);
    }

    private List<SysUser> resolveApprovers(WorkflowNode node, SysUser applicant) {
        Map<Long, SysUser> resolved = new LinkedHashMap<>();
        for (WorkflowNodeParticipant rule : nodeParticipantMapper.findByNode(node.getId())) {
            boolean selfAllowed = Boolean.TRUE.equals(rule.getAllowSelfApproval());
            for (SysUser candidate : candidatesOf(rule, applicant)) {
                if (candidate == null || !isUsable(candidate)) {
                    continue;
                }
                if (!selfAllowed && candidate.getId().equals(applicant.getId())) {
                    continue;
                }
                resolved.putIfAbsent(candidate.getId(), candidate);
            }
        }
        return new ArrayList<>(resolved.values());
    }

    private List<SysUser> candidatesOf(WorkflowNodeParticipant rule, SysUser applicant) {
        return switch (rule.getRuleType()) {
            case WorkflowNodeParticipant.RULE_USER -> rule.getSourceId() == null
                    ? List.of()
                    : List.of(userMapper.selectById(rule.getSourceId()));
            case WorkflowNodeParticipant.RULE_ROLE -> rule.getSourceId() == null
                    ? List.of()
                    : userMapper.findActiveByRoleId(rule.getSourceId());
            case WorkflowNodeParticipant.RULE_DEPT -> {
                SysDepartment dept = rule.getSourceId() == null
                        ? applicantDepartment(applicant)
                        : departmentMapper.selectById(rule.getSourceId());
                yield deptCandidates(dept, rule.getDeptScope());
            }
            default -> List.of();
        };
    }

    private List<SysUser> deptCandidates(SysDepartment dept, String deptScope) {
        if (dept == null) {
            return List.of();
        }
        if (WorkflowNodeParticipant.SCOPE_ALL.equals(deptScope)) {
            return userMapper.findActiveByDeptId(dept.getId());
        }
        if (dept.getManagerId() == null) {
            return List.of();
        }
        SysUser manager = userMapper.selectById(dept.getManagerId());
        return manager == null ? List.of() : List.of(manager);
    }

    private SysDepartment applicantDepartment(SysUser applicant) {
        return applicant.getDeptId() == null ? null : departmentMapper.selectById(applicant.getDeptId());
    }

    private boolean isUsable(SysUser user) {
        return Integer.valueOf(0).equals(user.getStatus())
                && !Boolean.TRUE.equals(user.getIsDeleted());
    }

    private WorkflowAssigneeView toAssigneeView(WorkflowNodeParticipant rule) {
        String text;
        String sourceName = null;
        switch (rule.getRuleType()) {
            case WorkflowNodeParticipant.RULE_USER -> {
                text = "指定用户";
                SysUser user = rule.getSourceId() == null ? null : userMapper.selectById(rule.getSourceId());
                sourceName = user == null ? null : displayName(user);
            }
            case WorkflowNodeParticipant.RULE_ROLE -> {
                text = "按角色";
                SysRole role = rule.getSourceId() == null ? null : roleMapper.selectById(rule.getSourceId());
                sourceName = role == null ? null : role.getName();
            }
            case WorkflowNodeParticipant.RULE_DEPT -> {
                text = WorkflowNodeParticipant.SCOPE_ALL.equals(rule.getDeptScope())
                        ? "部门全员" : "部门主管";
                SysDepartment dept = rule.getSourceId() == null
                        ? null : departmentMapper.selectById(rule.getSourceId());
                sourceName = dept == null ? "申请人所在部门" : dept.getName();
            }
            default -> text = "未知规则";
        }
        return new WorkflowAssigneeView(rule.getRuleType(), text, rule.getSourceId(), sourceName);
    }

    private String displayName(SysUser user) {
        return user.getNickname() == null || user.getNickname().isBlank()
                ? user.getUsername() : user.getNickname();
    }

    @Transactional
    public void disable(Long id) {
        WorkflowPackage pkg = packageMapper.selectById(id);
        if (pkg == null) {
            throw BusinessException.notFound("流程定义不存在");
        }
        pkg.setStatus(1);
        packageMapper.updateById(pkg);
    }

    public record ResolvedFlow(Long versionId, String flowCode, Integer versionNo,
                               String definitionSnapshot, List<ResolvedNode> nodes) {
    }

    public record ResolvedNode(String nodeCode, String nodeName, Long definitionId,
                               List<SysUser> approvers) {
    }
}
