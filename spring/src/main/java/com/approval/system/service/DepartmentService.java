package com.approval.system.service;

import com.approval.audit.AuditContext;
import com.approval.auth.SessionInvalidator;
import com.approval.common.BusinessException;
import com.approval.system.dto.DepartmentRequest;
import com.approval.system.dto.DepartmentView;
import com.approval.system.entity.SysDepartment;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysUserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DepartmentService {

    private static final int MAX_DEPTH = 32;
    private static final int MAX_LEVEL = 5;

    private final SysDepartmentMapper departmentMapper;
    private final SysUserMapper userMapper;
    private final SessionInvalidator sessionInvalidator;

    public List<DepartmentView> list() {
        List<SysDepartment> departments = departmentMapper.selectList(
                Wrappers.lambdaQuery(SysDepartment.class)
                        .orderByAsc(SysDepartment::getLevel)
                        .orderByAsc(SysDepartment::getOrder)
                        .orderByAsc(SysDepartment::getId));
        Map<Long, SysUser> managers = loadManagers(departments);
        return departments.stream()
                .map(department -> toView(department, managers.get(department.getManagerId())))
                .toList();
    }

    @Transactional
    public Long create(DepartmentRequest request) {
        if (departmentMapper.findByCode(request.code()) != null) {
            throw BusinessException.conflict("部门编码已存在");
        }
        SysDepartment department = new SysDepartment();
        apply(department, request, null);
        departmentMapper.insert(department);
        return department.getId();
    }

    @Transactional
    public void update(Long id, DepartmentRequest request) {
        SysDepartment department = require(id);
        SysDepartment sameCode = departmentMapper.findByCode(request.code());
        if (sameCode != null && !sameCode.getId().equals(id)) {
            throw BusinessException.conflict("部门编码已存在");
        }
        String oldAncestors = department.getAncestors();
        Long oldManagerId = department.getManagerId();
        AuditContext.put("before", departmentSnapshot(department));
        apply(department, request, id);
        departmentMapper.updateById(department);
        AuditContext.put("after", departmentSnapshot(department));
        if (!Objects.equals(oldAncestors, department.getAncestors())) {
            refreshDescendants(department);
        }
        if (!Objects.equals(oldManagerId, department.getManagerId())) {
            revokeDepartmentMembers(id);
        }
    }

    @Transactional
    public void delete(Long id) {
        require(id);
        if (departmentMapper.countUsers(id) > 0) {
            throw BusinessException.conflict("部门下仍有用户，不能删除");
        }
        if (departmentMapper.countChildren(id) > 0) {
            throw BusinessException.conflict("部门下仍有子部门，不能删除");
        }
        departmentMapper.update(null, Wrappers.lambdaUpdate(SysDepartment.class)
                .eq(SysDepartment::getId, id)
                .set(SysDepartment::getIsDeleted, true)
                .set(SysDepartment::getDeletedTime, OffsetDateTime.now())
                .set(SysDepartment::getDeletedId, currentUserId()));
    }

    private Map<String, Object> departmentSnapshot(SysDepartment department) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("code", department.getCode());
        snapshot.put("name", department.getName());
        snapshot.put("status", department.getStatus());
        snapshot.put("parentId", department.getParentId());
        snapshot.put("managerId", department.getManagerId());
        snapshot.put("ancestors", department.getAncestors());
        return snapshot;
    }

    public SysDepartment require(Long id) {
        SysDepartment department = departmentMapper.selectById(id);
        if (department == null) {
            throw BusinessException.notFound("部门不存在");
        }
        return department;
    }

    private void apply(SysDepartment department, DepartmentRequest request, Long currentId) {
        SysDepartment parent = resolveParent(request.parentId(), currentId);
        int level = parent == null ? 1 : parent.getLevel() + 1;
        String ancestors = parent == null ? "0" : parent.getAncestors() + "," + parent.getId();
        if (level > MAX_LEVEL) {
            throw new BusinessException("部门最多支持 " + MAX_LEVEL + " 级");
        }
        if (currentId != null) {
            int subtreeDepth = subtreeDepth(currentId);
            if (level + subtreeDepth > MAX_LEVEL) {
                throw new BusinessException("调整后子部门层级将超过 " + MAX_LEVEL + " 级");
            }
        }

        department.setCode(request.code());
        department.setName(request.name());
        department.setDescription(request.description());
        department.setOrder(request.order() == null ? 0 : request.order());
        department.setStatus(request.status() == null ? 0 : normalizeStatus(request.status()));
        department.setPhone(request.phone());
        department.setEmail(request.email());
        department.setParentId(parent == null ? null : parent.getId());
        department.setAncestors(ancestors);
        department.setLevel(level);
        department.setManagerId(validateManager(request.managerId(), currentId));
    }

    private SysDepartment resolveParent(Long parentId, Long currentId) {
        if (parentId == null) {
            return null;
        }
        if (parentId.equals(currentId)) {
            throw new BusinessException("上级部门不能是自身");
        }
        SysDepartment parent = departmentMapper.selectById(parentId);
        if (parent == null) {
            throw new BusinessException("上级部门不存在");
        }
        if (parent.getStatus() != null && parent.getStatus() != 0) {
            throw new BusinessException("上级部门已停用");
        }
        if (currentId != null) {
            ensureNoCycle(parentId, currentId);
        }
        return parent;
    }

    /**
     * 从目标上级向上回溯，命中当前部门说明把部门挂到了自己的子树下。
     */
    private void ensureNoCycle(Long parentId, Long currentId) {
        Long cursor = parentId;
        for (int depth = 0; depth < MAX_DEPTH && cursor != null; depth++) {
            if (cursor.equals(currentId)) {
                throw new BusinessException("上级部门不能是自身的下级");
            }
            SysDepartment node = departmentMapper.selectById(cursor);
            cursor = node == null ? null : node.getParentId();
        }
        if (cursor != null) {
            throw new BusinessException("部门层级过深或存在环，请检查");
        }
    }

    /**
     * 当前部门子树的相对深度：无子部门为 0。
     */
    private int subtreeDepth(Long id) {
        Map<Long, List<SysDepartment>> children = loadChildren();
        return depth(id, children, 0);
    }

    private int depth(Long id, Map<Long, List<SysDepartment>> children, int current) {
        List<SysDepartment> nodes = children.getOrDefault(id, List.of());
        int max = current;
        for (SysDepartment child : nodes) {
            max = Math.max(max, depth(child.getId(), children, current + 1));
        }
        return max;
    }

    /**
     * 部门移动后，整棵子树的 ancestors / level 必须跟着重算。
     *
     * <p>每个节点必须用"真实父节点"计算，不能复用上一个出队节点；
     * 否则同一父节点下的第二个兄弟会被当成第一个兄弟的子节点。
     */
    private void refreshDescendants(SysDepartment parent) {
        Map<Long, List<SysDepartment>> children = loadChildren();
        Deque<SysDepartment> queue = new ArrayDeque<>();
        Map<Long, SysDepartment> realParent = new HashMap<>();
        for (SysDepartment child : children.getOrDefault(parent.getId(), List.of())) {
            realParent.put(child.getId(), parent);
            queue.add(child);
        }
        while (!queue.isEmpty()) {
            SysDepartment child = queue.poll();
            SysDepartment owner = realParent.get(child.getId());
            child.setAncestors(owner.getAncestors() + "," + owner.getId());
            child.setLevel(owner.getLevel() + 1);
            departmentMapper.updateById(child);
            for (SysDepartment grandChild : children.getOrDefault(child.getId(), List.of())) {
                realParent.put(grandChild.getId(), child);
                queue.add(grandChild);
            }
        }
    }

    /**
     * 部门主管变更会影响 DEPT 审批人解析，让该部门子树内用户的会话失效。
     */
    private void revokeDepartmentMembers(Long departmentId) {
        for (Long deptId : departmentMapper.findSubtreeIds(departmentId)) {
            for (SysUser member : userMapper.findActiveByDeptId(deptId)) {
                sessionInvalidator.revokeAllSessions(member.getId());
            }
        }
    }

    private Map<Long, List<SysDepartment>> loadChildren() {
        Map<Long, List<SysDepartment>> result = new HashMap<>();
        for (SysDepartment department : departmentMapper.selectList(null)) {
            if (department.getParentId() != null) {
                result.computeIfAbsent(department.getParentId(), key -> new java.util.ArrayList<>())
                        .add(department);
            }
        }
        return result;
    }

    private Long validateManager(Long managerId, Long currentId) {
        if (managerId == null) {
            return null;
        }
        SysUser manager = userMapper.selectById(managerId);
        if (manager == null) {
            throw new BusinessException("指定的主管不存在");
        }
        if (manager.getStatus() != null && manager.getStatus() != 0) {
            throw new BusinessException("指定的主管已停用");
        }
        if (currentId != null && manager.getDeptId() != null && !manager.getDeptId().equals(currentId)) {
            throw new BusinessException("主管必须属于本部门");
        }
        return managerId;
    }

    private int normalizeStatus(Integer status) {
        if (status != 0 && status != 1) {
            throw new BusinessException("状态取值只能是 0 或 1");
        }
        return status;
    }

    private Map<Long, SysUser> loadManagers(List<SysDepartment> departments) {
        List<Long> managerIds = departments.stream()
                .map(SysDepartment::getManagerId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (managerIds.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(managerIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity()));
    }

    private DepartmentView toView(SysDepartment department, SysUser manager) {
        return new DepartmentView(
                department.getId(),
                department.getParentId(),
                department.getAncestors(),
                department.getLevel(),
                department.getCode(),
                department.getName(),
                department.getManagerId(),
                manager == null ? null : manager.getNickname() != null
                        ? manager.getNickname() : manager.getUsername(),
                department.getStatus(),
                department.getPhone(),
                department.getEmail(),
                department.getDescription(),
                department.getOrder(),
                departmentMapper.countUsers(department.getId()),
                department.getCreatedTime());
    }

    private Long currentUserId() {
        var authentication = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof com.approval.security.LoginUser user) {
            return user.getId();
        }
        return null;
    }
}
