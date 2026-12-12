package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.common.PageResult;
import com.approval.system.dto.RoleBrief;
import com.approval.system.dto.UserCreateRequest;
import com.approval.system.dto.UserUpdateRequest;
import com.approval.system.dto.UserView;
import com.approval.system.entity.SysRole;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysUserMapper;
import com.approval.system.mapper.SysUserRoleMapper;
import com.approval.system.mapper.UserRoleRow;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UserService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysDepartmentMapper departmentMapper;
    private final PasswordEncoder passwordEncoder;

    public PageResult<UserView> page(long pageNo, long pageSize, String keyword) {
        LambdaQueryWrapper<SysUser> wrapper = Wrappers.lambdaQuery(SysUser.class);
        if (StringUtils.hasText(keyword)) {
            wrapper.and(q -> q.like(SysUser::getUsername, keyword)
                    .or().like(SysUser::getNickname, keyword));
        }
        wrapper.orderByDesc(SysUser::getId);

        IPage<SysUser> result = userMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        Map<Long, List<RoleBrief>> rolesByUser = loadRoles(result.getRecords().stream().map(SysUser::getId).toList());
        Map<Long, String> departments = loadDepartments(result.getRecords());

        List<UserView> records = result.getRecords().stream()
                .map(user -> toView(user, rolesByUser.getOrDefault(user.getId(), List.of()),
                        user.getDepartmentId() == null ? null : departments.get(user.getDepartmentId())))
                .toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    public UserView get(Long id) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BusinessException.notFound("用户不存在");
        }
        List<RoleBrief> roles = roleMapper.findRolesByUserId(id).stream()
                .map(role -> new RoleBrief(role.getId(), role.getCode(), role.getName()))
                .toList();
        return toView(user, roles, departmentName(user.getDepartmentId()));
    }

    @Transactional
    public Long create(UserCreateRequest request) {
        if (userMapper.findByUsername(request.username()) != null) {
            throw BusinessException.conflict("用户名已存在");
        }
        SysUser user = new SysUser();
        user.setUsername(request.username());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setNickname(StringUtils.hasText(request.nickname()) ? request.nickname() : request.username());
        user.setEmail(request.email());
        user.setPhone(request.phone());
        user.setDepartmentId(validateDepartment(request.departmentId()));
        user.setStatus(normalizeStatus(request.status()));
        user.setFailedAttempts(0);
        user.setMfaEnabled(false);
        userMapper.insert(user);
        replaceRoles(user.getId(), request.roleIds());
        return user.getId();
    }

    @Transactional
    public void update(Long id, UserUpdateRequest request) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BusinessException.notFound("用户不存在");
        }
        user.setNickname(request.nickname());
        user.setEmail(request.email());
        user.setPhone(request.phone());
        user.setDepartmentId(validateDepartment(request.departmentId()));
        if (request.status() != null) {
            user.setStatus(normalizeStatus(request.status()));
        }
        userMapper.updateById(user);
        if (request.roleIds() != null) {
            replaceRoles(id, request.roleIds());
        }
    }

    @Transactional
    public void delete(Long id, Long currentUserId) {
        if (id.equals(currentUserId)) {
            throw new BusinessException("不能删除当前登录账号");
        }
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BusinessException.notFound("用户不存在");
        }
        markDeleted(id, currentUserId);
        userRoleMapper.deleteByUserId(id);
    }

    public void resetPassword(Long id, String rawPassword) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BusinessException.notFound("用户不存在");
        }
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        userMapper.updateById(user);
    }

    @Transactional
    protected void replaceRoles(Long userId, List<Long> roleIds) {
        userRoleMapper.deleteByUserId(userId);
        if (roleIds == null || roleIds.isEmpty()) {
            return;
        }
        List<Long> distinct = roleIds.stream().distinct().toList();
        List<SysRole> roles = roleMapper.selectBatchIds(distinct);
        if (roles.size() != distinct.size()) {
            throw new BusinessException("包含不存在的角色");
        }
        distinct.forEach(roleId -> userRoleMapper.insert(userId, roleId));
    }

    private Map<Long, List<RoleBrief>> loadRoles(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<RoleBrief>> result = new HashMap<>();
        for (UserRoleRow row : userRoleMapper.findRoleRowsByUserIds(userIds)) {
            result.computeIfAbsent(row.getUserId(), key -> new ArrayList<>())
                    .add(new RoleBrief(row.getId(), row.getCode(), row.getName()));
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

    private void markDeleted(Long id, Long currentUserId) {
        userMapper.update(null, Wrappers.lambdaUpdate(SysUser.class)
                .eq(SysUser::getId, id)
                .set(SysUser::getIsDeleted, true)
                .set(SysUser::getDeletedTime, java.time.OffsetDateTime.now())
                .set(SysUser::getDeletedId, currentUserId));
    }

    private Long validateDepartment(Long departmentId) {        if (departmentId == null) {
            return null;
        }
        if (departmentMapper.selectById(departmentId) == null) {
            throw new BusinessException("部门不存在");
        }
        return departmentId;
    }

    private String departmentName(Long departmentId) {
        if (departmentId == null) {
            return null;
        }
        var department = departmentMapper.selectById(departmentId);
        return department == null ? null : department.getName();
    }

    private Map<Long, String> loadDepartments(List<SysUser> users) {
        List<Long> ids = users.stream()
                .map(SysUser::getDepartmentId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>();
        departmentMapper.selectBatchIds(ids).forEach(item -> result.put(item.getId(), item.getName()));
        return result;
    }

    private UserView toView(SysUser user, List<RoleBrief> roles, String departmentName) {
        return new UserView(user.getId(), user.getUsername(), user.getNickname(), user.getEmail(),
                user.getPhone(), user.getDepartmentId(), departmentName, user.getStatus(),
                Boolean.TRUE.equals(user.getMfaEnabled()), roles, user.getLastLoginAt(), user.getCreatedTime());
    }
}
