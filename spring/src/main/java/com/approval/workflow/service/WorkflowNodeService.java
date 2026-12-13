package com.approval.workflow.service;

import com.approval.common.BusinessException;
import com.approval.system.entity.SysDepartment;
import com.approval.system.entity.SysRole;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysUserMapper;
import com.approval.workflow.dto.NodeLibraryRequest;
import com.approval.workflow.dto.NodeLibraryView;
import com.approval.workflow.dto.NodeParticipantRequest;
import com.approval.workflow.dto.NodeParticipantView;
import com.approval.workflow.entity.WorkflowNode;
import com.approval.workflow.entity.WorkflowNodeParticipant;
import com.approval.workflow.mapper.WorkflowActivityMapper;
import com.approval.workflow.mapper.WorkflowNodeMapper;
import com.approval.workflow.mapper.WorkflowNodeParticipantMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 节点管理：节点库的增删改查与办理人配置。
 *
 * <p>节点是跨流程复用的配置；流程模板发布时把节点配置快照进活动，运行期只读快照。
 */
@Service
@RequiredArgsConstructor
@Transactional
public class WorkflowNodeService {

    private final WorkflowNodeMapper nodeMapper;
    private final WorkflowNodeParticipantMapper participantMapper;
    private final WorkflowActivityMapper activityMapper;
    private final SysUserMapper userMapper;
    private final SysDepartmentMapper departmentMapper;
    private final SysRoleMapper roleMapper;

    @Transactional(readOnly = true)
    public List<NodeLibraryView> list() {
        return nodeMapper.selectList(Wrappers.<WorkflowNode>lambdaQuery()
                        .eq(WorkflowNode::getIsDeleted, false)
                        .orderByAsc(WorkflowNode::getId))
                .stream()
                .map(this::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public NodeLibraryView get(Long id) {
        return toView(require(id));
    }

    public Long create(NodeLibraryRequest request) {
        String code = normalizeCode(request.code());
        if (nodeMapper.findByCode(code) != null) {
            throw new BusinessException("节点编码已存在：" + code);
        }
        validateParticipants(request);

        WorkflowNode node = new WorkflowNode();
        node.setCode(code);
        node.setName(request.name().trim());
        node.setExecutorType(request.executorType());
        node.setDescription(request.description());
        node.setConfig(defaultConfig(request.config()));
        node.setStatus(request.status() == null ? 0 : request.status());
        node.setIsDeleted(false);
        nodeMapper.insert(node);

        replaceParticipants(node.getId(), request.participants());
        return node.getId();
    }

    public void update(Long id, NodeLibraryRequest request) {
        WorkflowNode node = require(id);
        String code = normalizeCode(request.code());
        WorkflowNode sameCode = nodeMapper.findByCode(code);
        if (sameCode != null && !sameCode.getId().equals(id)) {
            throw new BusinessException("节点编码已存在：" + code);
        }
        validateParticipants(request);

        node.setCode(code);
        node.setName(request.name().trim());
        node.setExecutorType(request.executorType());
        node.setDescription(request.description());
        node.setConfig(defaultConfig(request.config()));
        node.setStatus(request.status() == null ? 0 : request.status());
        node.setUpdatedTime(OffsetDateTime.now());
        nodeMapper.updateById(node);

        replaceParticipants(id, request.participants());
    }

    public void delete(Long id) {
        WorkflowNode node = require(id);
        int referenced = activityMapper.countByNodeId(id);
        if (referenced > 0) {
            throw new BusinessException("节点已被 " + referenced + " 个流程引用，不能删除");
        }
        participantMapper.delete(Wrappers.<WorkflowNodeParticipant>lambdaQuery()
                .eq(WorkflowNodeParticipant::getNodeId, id));
        nodeMapper.update(null, Wrappers.<WorkflowNode>lambdaUpdate()
                .eq(WorkflowNode::getId, id)
                .set(WorkflowNode::getIsDeleted, true)
                .set(WorkflowNode::getDeletedTime, OffsetDateTime.now()));
    }

    private WorkflowNode require(Long id) {
        WorkflowNode node = nodeMapper.selectById(id);
        if (node == null || Boolean.TRUE.equals(node.getIsDeleted())) {
            throw BusinessException.notFound("节点不存在");
        }
        return node;
    }

    private void replaceParticipants(Long nodeId, List<NodeParticipantRequest> requests) {
        participantMapper.delete(Wrappers.<WorkflowNodeParticipant>lambdaQuery()
                .eq(WorkflowNodeParticipant::getNodeId, nodeId));
        if (requests == null || requests.isEmpty()) {
            return;
        }
        int index = 0;
        for (NodeParticipantRequest request : requests) {
            WorkflowNodeParticipant participant = new WorkflowNodeParticipant();
            participant.setNodeId(nodeId);
            participant.setRuleType(request.ruleType());
            participant.setSourceId(request.sourceId());
            participant.setDeptScope(StringUtils.hasText(request.deptScope())
                    ? request.deptScope()
                    : WorkflowNodeParticipant.SCOPE_MANAGER);
            participant.setAllowSelfApproval(Boolean.TRUE.equals(request.allowSelfApproval()));
            participant.setPriority(request.priority() == null ? index : request.priority());
            participant.setStatus(0);
            participant.setIsDeleted(false);
            participantMapper.insert(participant);
            index++;
        }
    }

    private void validateParticipants(NodeLibraryRequest request) {
        List<NodeParticipantRequest> participants =
                request.participants() == null ? List.of() : request.participants();
        boolean manual = WorkflowNode.EXECUTOR_MANUAL.equals(request.executorType());

        if (manual && participants.isEmpty()) {
            throw new BusinessException("人工节点至少需要一条办理人规则");
        }
        if (!manual && !participants.isEmpty()) {
            throw new BusinessException("Agent 节点不能配置办理人规则");
        }

        Set<String> seen = new HashSet<>();
        for (NodeParticipantRequest participant : participants) {
            String key = participant.ruleType() + ":" + (participant.sourceId() == null ? 0 : participant.sourceId());
            if (!seen.add(key)) {
                throw new BusinessException("办理人规则重复：" + key);
            }
            if (WorkflowNodeParticipant.RULE_USER.equals(participant.ruleType())) {
                if (participant.sourceId() == null) {
                    throw new BusinessException("选人规则必须指定用户");
                }
                SysUser user = userMapper.selectById(participant.sourceId());
                if (user == null || Boolean.TRUE.equals(user.getIsDeleted())) {
                    throw new BusinessException("用户不存在：" + participant.sourceId());
                }
            } else if (WorkflowNodeParticipant.RULE_DEPT.equals(participant.ruleType())) {
                if (participant.sourceId() != null) {
                    SysDepartment dept = departmentMapper.selectById(participant.sourceId());
                    if (dept == null || Boolean.TRUE.equals(dept.getIsDeleted())) {
                        throw new BusinessException("部门不存在：" + participant.sourceId());
                    }
                }
            } else if (WorkflowNodeParticipant.RULE_ROLE.equals(participant.ruleType())) {
                if (participant.sourceId() == null) {
                    throw new BusinessException("角色规则必须指定角色");
                }
                SysRole role = roleMapper.selectById(participant.sourceId());
                if (role == null || Boolean.TRUE.equals(role.getIsDeleted())) {
                    throw new BusinessException("角色不存在：" + participant.sourceId());
                }
            } else {
                throw new BusinessException("未知规则类型：" + participant.ruleType());
            }
        }
    }

    private NodeLibraryView toView(WorkflowNode node) {
        List<NodeParticipantView> participants = participantMapper.findByNode(node.getId()).stream()
                .map(this::toParticipantView)
                .toList();
        return new NodeLibraryView(node.getId(), node.getCode(), node.getName(),
                node.getExecutorType(), node.getDescription(), node.getConfig(),
                node.getStatus(), participants);
    }

    private NodeParticipantView toParticipantView(WorkflowNodeParticipant participant) {
        return new NodeParticipantView(participant.getId(), participant.getRuleType(),
                participant.getSourceId(), sourceName(participant), participant.getDeptScope(),
                participant.getAllowSelfApproval(), participant.getPriority(), participant.getStatus());
    }

    private String sourceName(WorkflowNodeParticipant participant) {
        if (participant.getSourceId() == null) {
            return "申请人所在部门";
        }
        if (WorkflowNodeParticipant.RULE_USER.equals(participant.getRuleType())) {
            SysUser user = userMapper.selectById(participant.getSourceId());
            if (user == null) {
                return null;
            }
            return StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
        }
        if (WorkflowNodeParticipant.RULE_ROLE.equals(participant.getRuleType())) {
            SysRole role = roleMapper.selectById(participant.getSourceId());
            return role == null ? null : role.getName();
        }
        SysDepartment dept = departmentMapper.selectById(participant.getSourceId());
        return dept == null ? null : dept.getName();
    }

    private String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private String defaultConfig(String config) {
        return StringUtils.hasText(config) ? config : "{}";
    }
}
