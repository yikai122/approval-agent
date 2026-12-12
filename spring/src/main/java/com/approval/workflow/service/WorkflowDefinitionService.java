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
import com.approval.workflow.entity.WorkflowPackage;
import com.approval.workflow.entity.WorkflowParticipant;
import com.approval.workflow.entity.WorkflowProcess;
import com.approval.workflow.entity.WorkflowTransition;
import com.approval.workflow.mapper.WorkflowActivityMapper;
import com.approval.workflow.mapper.WorkflowPackageMapper;
import com.approval.workflow.mapper.WorkflowParticipantMapper;
import com.approval.workflow.mapper.WorkflowProcessMapper;
import com.approval.workflow.mapper.WorkflowTransitionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WorkflowDefinitionService {

    private static final String NODE_MANUAL = "MANUAL_APPROVAL";

    private final WorkflowPackageMapper packageMapper;
    private final WorkflowProcessMapper processMapper;
    private final WorkflowActivityMapper activityMapper;
    private final WorkflowTransitionMapper transitionMapper;
    private final WorkflowParticipantMapper participantMapper;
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
            List<WorkflowAssigneeView> assignees = participantMapper.findByNode(activity.getId()).stream()
                    .map(this::toAssigneeView)
                    .toList();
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

    @Transactional
    public void disable(Long id) {
        WorkflowPackage pkg = packageMapper.selectById(id);
        if (pkg == null) {
            throw BusinessException.notFound("流程定义不存在");
        }
        pkg.setStatus(1);
        packageMapper.updateById(pkg);
    }

    /**
     * 按单据类型解析当前发布的流程版本与审批节点。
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
            if (!NODE_MANUAL.equals(activity.getNodeType())) {
                continue;
            }
            SysUser approver = resolveApprover(activity, applicant);
            if (approver == null) {
                throw new BusinessException("流程节点未配置可用的审批人：" + activity.getName());
            }
            nodes.add(new ResolvedNode(activity.getNodeCode(), activity.getName(),
                    activity.getId(), approver));
        }
        if (nodes.isEmpty()) {
            throw new BusinessException("流程定义缺少人工审批节点");
        }
        return new ResolvedFlow(process.getId(), pkg.getCode(), process.getVersionNo(),
                process.getDefinitionSnapshot(), nodes);
    }

    private SysUser resolveApprover(WorkflowActivity activity, SysUser applicant) {
        for (WorkflowParticipant rule : participantMapper.findByNode(activity.getId())) {
            SysUser user = switch (rule.getRuleType()) {
                case "USER" -> rule.getSourceId() == null ? null : userMapper.selectById(rule.getSourceId());
                case "ROLE" -> rule.getSourceId() == null ? null
                        : userMapper.findFirstActiveByRoleId(rule.getSourceId());
                case "DEPT" -> departmentManager(applicant);
                case "FALLBACK" -> userMapper.findFirstActiveAdmin();
                default -> null;
            };
            if (isUsable(user, applicant)) {
                return user;
            }
        }
        // 规则未命中时回落到管理员，避免申请卡死
        SysUser admin = userMapper.findFirstActiveAdmin();
        return isUsable(admin, applicant) ? admin : null;
    }

    private SysUser departmentManager(SysUser applicant) {
        if (applicant.getDeptId() == null) {
            return null;
        }
        SysDepartment department = departmentMapper.selectById(applicant.getDeptId());
        if (department == null || department.getManagerId() == null) {
            return null;
        }
        return userMapper.selectById(department.getManagerId());
    }

    private boolean isUsable(SysUser user, SysUser applicant) {
        return user != null
                && Integer.valueOf(0).equals(user.getStatus())
                && !user.getId().equals(applicant.getId());
    }

    private WorkflowAssigneeView toAssigneeView(WorkflowParticipant rule) {
        String text;
        String sourceName = null;
        switch (rule.getRuleType()) {
            case "USER" -> {
                text = "指定用户";
                SysUser user = rule.getSourceId() == null ? null : userMapper.selectById(rule.getSourceId());
                sourceName = user == null ? null : displayName(user);
            }
            case "ROLE" -> {
                text = "按角色";
                SysRole role = rule.getSourceId() == null ? null : roleMapper.selectById(rule.getSourceId());
                sourceName = role == null ? null : role.getName();
            }
            case "DEPT" -> {
                text = "部门负责人";
                sourceName = "申请人所在部门主管";
            }
            default -> {
                text = "兜底";
                sourceName = "系统管理员";
            }
        }
        return new WorkflowAssigneeView(rule.getRuleType(), text, rule.getSourceId(), sourceName);
    }

    private String displayName(SysUser user) {
        return StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
    }

    public record ResolvedFlow(Long versionId, String flowCode, Integer versionNo,
                               String definitionSnapshot, List<ResolvedNode> nodes) {
    }

    public record ResolvedNode(String nodeCode, String nodeName, Long definitionId,
                               SysUser approver) {
    }
}
