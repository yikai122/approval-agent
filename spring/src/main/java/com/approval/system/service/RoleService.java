package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.common.PageResult;
import com.approval.system.dto.RoleRequest;
import com.approval.system.dto.RoleView;
import com.approval.system.entity.SysPermission;
import com.approval.system.entity.SysRole;
import com.approval.system.mapper.RolePermissionRow;
import com.approval.system.mapper.SysPermissionMapper;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class RoleService {

    private static final String BUILT_IN_ADMIN = "ADMIN";

    private final SysRoleMapper roleMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysUserRoleMapper userRoleMapper;

    public PageResult<RoleView> page(long pageNo, long pageSize, String keyword) {
        LambdaQueryWrapper<SysRole> wrapper = Wrappers.lambdaQuery(SysRole.class);
        if (StringUtils.hasText(keyword)) {
            wrapper.and(q -> q.like(SysRole::getCode, keyword).or().like(SysRole::getName, keyword));
        }
        wrapper.orderByAsc(SysRole::getId);

        IPage<SysRole> result = roleMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        Map<Long, List<Long>> permissions = loadPermissions();

        List<RoleView> records = result.getRecords().stream()
                .map(role -> toView(role, permissions.getOrDefault(role.getId(), List.of())))
                .toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    public List<RoleView> listAll() {
        Map<Long, List<Long>> permissions = loadPermissions();
        return roleMapper.selectList(Wrappers.lambdaQuery(SysRole.class).orderByAsc(SysRole::getId))
                .stream()
                .map(role -> toView(role, permissions.getOrDefault(role.getId(), List.of())))
                .toList();
    }

    public List<SysPermission> listPermissions() {
        return permissionMapper.selectList(
                Wrappers.lambdaQuery(SysPermission.class).orderByAsc(SysPermission::getId));
    }

    @Transactional
    public Long create(RoleRequest request) {
        if (roleMapper.selectCount(Wrappers.lambdaQuery(SysRole.class)
                .eq(SysRole::getCode, request.code())) > 0) {
            throw BusinessException.conflict("角色标识已存在");
        }
        SysRole role = new SysRole();
        role.setCode(request.code());
        role.setName(request.name());
        role.setDescription(request.description());
        roleMapper.insert(role);
        replacePermissions(role.getId(), request.permissionIds());
        return role.getId();
    }

    @Transactional
    public void update(Long id, RoleRequest request) {
        SysRole role = roleMapper.selectById(id);
        if (role == null) {
            throw BusinessException.notFound("角色不存在");
        }
        if (BUILT_IN_ADMIN.equals(role.getCode()) && !BUILT_IN_ADMIN.equals(request.code())) {
            throw new BusinessException("内置管理员的角色标识不可修改");
        }
        boolean codeChanged = !role.getCode().equals(request.code());
        if (codeChanged && roleMapper.selectCount(Wrappers.lambdaQuery(SysRole.class)
                .eq(SysRole::getCode, request.code())
                .ne(SysRole::getId, id)) > 0) {
            throw BusinessException.conflict("角色标识已存在");
        }
        role.setCode(request.code());
        role.setName(request.name());
        role.setDescription(request.description());
        roleMapper.updateById(role);
        if (request.permissionIds() != null) {
            replacePermissions(id, request.permissionIds());
        }
    }

    @Transactional
    public void delete(Long id) {
        SysRole role = roleMapper.selectById(id);
        if (role == null) {
            throw BusinessException.notFound("角色不存在");
        }
        if (BUILT_IN_ADMIN.equals(role.getCode())) {
            throw BusinessException.forbidden("内置管理员角色不可删除");
        }
        if (userRoleMapper.countByRoleId(id) > 0) {
            throw BusinessException.conflict("该角色下仍有用户，无法删除");
        }
        roleMapper.update(null, Wrappers.lambdaUpdate(SysRole.class)
                .eq(SysRole::getId, id)
                .set(SysRole::getIsDeleted, true)
                .set(SysRole::getDeletedTime, java.time.OffsetDateTime.now()));
        rolePermissionMapper.deleteByRoleId(id);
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

    private Map<Long, List<Long>> loadPermissions() {
        Map<Long, List<Long>> result = new HashMap<>();
        for (RolePermissionRow row : rolePermissionMapper.findAllRows()) {
            result.computeIfAbsent(row.getRoleId(), key -> new ArrayList<>()).add(row.getPermissionId());
        }
        return result;
    }

    private RoleView toView(SysRole role, List<Long> permissionIds) {
        return new RoleView(role.getId(), role.getCode(), role.getName(), role.getDescription(),
                userRoleMapper.countByRoleId(role.getId()), permissionIds, role.getCreatedTime());
    }
}
