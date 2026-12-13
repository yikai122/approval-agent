package com.approval.system.service;

import com.approval.audit.AuditContext;
import com.approval.auth.SessionInvalidator;
import com.approval.common.BusinessException;
import com.approval.common.PageResult;
import com.approval.system.dto.PermissionView;
import com.approval.system.dto.RoleRequest;
import com.approval.system.dto.RoleView;
import com.approval.system.entity.SysPermission;
import com.approval.system.entity.SysRole;
import com.approval.system.mapper.RoleDeptRow;
import com.approval.system.mapper.RolePermissionRow;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysPermissionMapper;
import com.approval.system.mapper.SysRoleDeptMapper;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysRolePermissionMapper;
import com.approval.system.mapper.SysUserRoleMapper;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RoleService {

    private static final String BUILT_IN_ADMIN = "ADMIN";
    /** 内置角色：权限种子与审批人规则按 code 引用，删除或改 code 会破坏流程与权限。 */
    private static final Set<String> BUILT_IN_ROLES = Set.of("ADMIN", "MANAGER", "FINANCE", "STAFF");
    private static final Set<String> DATA_SCOPES =
            Set.of("ALL", "DEPT", "DEPT_AND_CHILD", "SELF", "CUSTOM");

    private final SysRoleMapper roleMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysRoleDeptMapper roleDeptMapper;
    private final SysDepartmentMapper departmentMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final GrantAuthorization grantAuthorization;
    private final SessionInvalidator sessionInvalidator;

    public PageResult<RoleView> page(long pageNo, long pageSize, String keyword) {
        LambdaQueryWrapper<SysRole> wrapper = Wrappers.lambdaQuery(SysRole.class);
        if (StringUtils.hasText(keyword)) {
            wrapper.and(q -> q.like(SysRole::getCode, keyword).or().like(SysRole::getName, keyword));
        }
        wrapper.orderByAsc(SysRole::getSort).orderByAsc(SysRole::getId);

        IPage<SysRole> result = roleMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        Map<Long, List<Long>> permissions = loadPermissions();
        Map<Long, List<Long>> depts = loadRoleDepts();

        List<RoleView> records = result.getRecords().stream()
                .map(role -> toView(role, permissions.getOrDefault(role.getId(), List.of()),
                        depts.getOrDefault(role.getId(), List.of())))
                .toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    public List<RoleView> listAll() {
        Map<Long, List<Long>> permissions = loadPermissions();
        Map<Long, List<Long>> depts = loadRoleDepts();
        return roleMapper.selectList(Wrappers.lambdaQuery(SysRole.class)
                        .orderByAsc(SysRole::getSort).orderByAsc(SysRole::getId))
                .stream()
                .map(role -> toView(role, permissions.getOrDefault(role.getId(), List.of()),
                        depts.getOrDefault(role.getId(), List.of())))
                .toList();
    }

    public List<PermissionView> listPermissions() {
        return permissionMapper.selectList(
                        Wrappers.<SysPermission>lambdaQuery()
                                .orderByAsc(SysPermission::getSort)
                                .orderByAsc(SysPermission::getId))
                .stream()
                .map(this::toPermissionView)
                .toList();
    }

    @Transactional
    public Long create(RoleRequest request) {
        if (roleMapper.selectCount(Wrappers.lambdaQuery(SysRole.class)
                .eq(SysRole::getCode, request.code())) > 0) {
            throw BusinessException.conflict("角色标识已存在");
        }
        String dataScope = normalizeDataScope(request.dataScope(), request.deptIds(), true);
        grantAuthorization.assertCanGrantPermissions(null, false, request.permissionIds());
        SysRole role = new SysRole();
        role.setCode(request.code());
        role.setName(request.name());
        role.setDescription(request.description());
        role.setStatus(normalizeStatus(request.status()));
        role.setSort(request.sort() == null ? 0 : request.sort());
        role.setBuiltIn(false);
        role.setDataScope(dataScope);
        roleMapper.insert(role);
        replacePermissions(role.getId(), request.permissionIds());
        replaceRoleDepts(role.getId(), dataScope, request.deptIds());
        return role.getId();
    }

    @Transactional
    public void update(Long id, RoleRequest request) {
        SysRole role = roleMapper.selectById(id);
        if (role == null) {
            throw BusinessException.notFound("角色不存在");
        }
        boolean builtIn = isBuiltIn(role);
        if (builtIn && !role.getCode().equals(request.code())) {
            throw new BusinessException("内置角色的标识不可修改");
        }
        boolean codeChanged = !role.getCode().equals(request.code());
        if (codeChanged && roleMapper.selectCount(Wrappers.lambdaQuery(SysRole.class)
                .eq(SysRole::getCode, request.code())
                .ne(SysRole::getId, id)) > 0) {
            throw BusinessException.conflict("角色标识已存在");
        }
        if (BUILT_IN_ADMIN.equals(role.getCode()) && request.status() != null && request.status() == 1) {
            throw new BusinessException("内置管理员角色不可停用");
        }
        if (builtIn && request.status() != null && request.status() == 1) {
            throw new BusinessException("内置角色不可停用");
        }
        grantAuthorization.assertCanModifyBuiltIn(builtIn);
        List<Long> previousPermissionIds = rolePermissionMapper.findPermissionIdsByRoleId(id);
        boolean permissionsChanged = request.permissionIds() != null
                && !sameIds(previousPermissionIds, request.permissionIds());
        if (request.permissionIds() != null) {
            grantAuthorization.assertCanGrantPermissions(id, builtIn, request.permissionIds());
        }
        if (BUILT_IN_ADMIN.equals(role.getCode())) {
            if (permissionsChanged) {
                throw new BusinessException("内置管理员角色权限不可修改");
            }
            if (request.dataScope() != null && !"ALL".equals(request.dataScope())) {
                throw new BusinessException("内置管理员角色数据范围不可修改");
            }
        }
        boolean statusDisabling = request.status() != null && request.status() == 1
                && !Integer.valueOf(1).equals(role.getStatus());
        String dataScope = normalizeDataScope(request.dataScope(), request.deptIds(), false);
        AuditContext.put("before", roleSnapshot(role, previousPermissionIds));
        role.setCode(request.code());
        role.setName(request.name());
        role.setDescription(request.description());
        if (request.status() != null) {
            role.setStatus(normalizeStatus(request.status()));
        }
        if (request.sort() != null) {
            role.setSort(request.sort());
        }
        if (dataScope != null) {
            role.setDataScope(dataScope);
        }
        roleMapper.updateById(role);
        if (request.permissionIds() != null) {
            replacePermissions(id, request.permissionIds());
        }
        replaceRoleDepts(id, role.getDataScope(), request.deptIds());
        AuditContext.put("after", roleSnapshot(role,
                request.permissionIds() == null ? previousPermissionIds : request.permissionIds()));
        if (permissionsChanged || statusDisabling) {
            revokeRoleUsers(id);
        }
    }

    @Transactional
    public void delete(Long id) {
        SysRole role = roleMapper.selectById(id);
        if (role == null) {
            throw BusinessException.notFound("角色不存在");
        }
        if (isBuiltIn(role)) {
            throw BusinessException.forbidden("内置角色不可删除");
        }
        if (userRoleMapper.countByRoleId(id) > 0) {
            throw BusinessException.conflict("该角色下仍有用户，无法删除");
        }
        roleMapper.update(null, Wrappers.lambdaUpdate(SysRole.class)
                .eq(SysRole::getId, id)
                .set(SysRole::getIsDeleted, true)
                .set(SysRole::getDeletedTime, OffsetDateTime.now())
                .set(SysRole::getDeletedId, currentUserId()));
        rolePermissionMapper.deleteByRoleId(id);
        roleDeptMapper.deleteByRoleId(id);
    }

    private void replacePermissions(Long roleId, List<Long> permissionIds) {
        rolePermissionMapper.deleteByRoleId(roleId);
        if (permissionIds == null || permissionIds.isEmpty()) {
            return;
        }
        List<Long> distinct = permissionIds.stream().distinct().toList();
        if (permissionMapper.selectBatchIds(distinct).size() != distinct.size()) {
            throw new BusinessException("包含不存在的权限");
        }
        distinct.forEach(permissionId -> rolePermissionMapper.insert(roleId, permissionId));
    }

    private void replaceRoleDepts(Long roleId, String dataScope, List<Long> deptIds) {
        roleDeptMapper.deleteByRoleId(roleId);
        if (!"CUSTOM".equals(dataScope) || deptIds == null || deptIds.isEmpty()) {
            return;
        }
        List<Long> distinct = deptIds.stream().distinct().toList();
        if (departmentMapper.selectBatchIds(distinct).size() != distinct.size()) {
            throw new BusinessException("包含不存在的部门");
        }
        Long actorId = currentUserId();
        distinct.forEach(deptId -> roleDeptMapper.insert(roleId, deptId, actorId));
    }

    /**
     * @param create 新建时必须给出合法范围；更新时 null 表示保持原值
     */
    private String normalizeDataScope(String dataScope, List<Long> deptIds, boolean create) {
        if (dataScope == null) {
            if (create) {
                return "SELF";
            }
            return null;
        }
        if (!DATA_SCOPES.contains(dataScope)) {
            throw new BusinessException("数据范围取值不合法");
        }
        if ("CUSTOM".equals(dataScope) && (deptIds == null || deptIds.isEmpty())) {
            throw new BusinessException("自定义数据范围至少选择一个部门");
        }
        return dataScope;
    }

    private boolean isBuiltIn(SysRole role) {
        return Boolean.TRUE.equals(role.getBuiltIn()) || BUILT_IN_ROLES.contains(role.getCode());
    }

    private Map<Long, List<Long>> loadPermissions() {
        Map<Long, List<Long>> result = new HashMap<>();
        for (RolePermissionRow row : rolePermissionMapper.findAllRows()) {
            result.computeIfAbsent(row.getRoleId(), key -> new ArrayList<>()).add(row.getPermissionId());
        }
        return result;
    }

    private Map<Long, List<Long>> loadRoleDepts() {
        Map<Long, List<Long>> result = new HashMap<>();
        for (RoleDeptRow row : roleDeptMapper.findAllRows()) {
            result.computeIfAbsent(row.getRoleId(), key -> new ArrayList<>()).add(row.getDeptId());
        }
        return result;
    }

    private int normalizeStatus(Integer status) {
        if (status == null) {
            return 0;
        }
        if (status != 0 && status != 1) {
            throw new BusinessException("状态取值只能是 0 或 1");
        }
        return status;
    }

    private RoleView toView(SysRole role, List<Long> permissionIds, List<Long> deptIds) {
        return new RoleView(role.getId(), role.getCode(), role.getName(), role.getStatus(),
                role.getSort(), Boolean.TRUE.equals(role.getBuiltIn()), role.getDataScope(),
                role.getDescription(), userRoleMapper.countByRoleId(role.getId()),
                deptIds, permissionIds, role.getCreatedTime());
    }

    private PermissionView toPermissionView(SysPermission permission) {
        return new PermissionView(permission.getId(), permission.getParentId(), permission.getCode(),
                permission.getName(), permission.getType(), permission.getRoutePath(),
                permission.getComponent(), permission.getIcon(), permission.getVisible(),
                permission.getStatus(), permission.getModule(), permission.getDescription(),
                permission.getSort());
    }

    private Map<String, Object> roleSnapshot(SysRole role, List<Long> permissionIds) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("code", role.getCode());
        snapshot.put("name", role.getName());
        snapshot.put("status", role.getStatus());
        snapshot.put("dataScope", role.getDataScope());
        snapshot.put("permissionIds", permissionIds == null ? List.of() : permissionIds.stream().distinct().toList());
        return snapshot;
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

    /**
     * 角色权限或状态变化后，让该角色下所有用户的会话失效，避免旧权限继续生效。
     */
    private void revokeRoleUsers(Long roleId) {
        for (Long userId : userRoleMapper.findUserIdsByRoleId(roleId)) {
            sessionInvalidator.revokeAllSessions(userId);
        }
    }

    private boolean sameIds(List<Long> current, List<Long> requested) {
        return new java.util.HashSet<>(current).equals(new java.util.HashSet<>(requested));
    }
}
