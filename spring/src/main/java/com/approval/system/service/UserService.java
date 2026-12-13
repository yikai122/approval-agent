package com.approval.system.service;

import com.approval.audit.AuditContext;
import com.approval.auth.SessionInvalidator;
import com.approval.common.BusinessException;
import com.approval.common.PageResult;
import com.approval.security.LoginUser;
import com.approval.system.dto.RoleBrief;
import com.approval.system.dto.UserCreateRequest;
import com.approval.system.dto.UserUpdateRequest;
import com.approval.system.dto.UserView;
import com.approval.system.entity.SysRole;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysPostMapper;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysUserMapper;
import com.approval.system.mapper.SysUserPostMapper;
import com.approval.system.mapper.SysUserRoleMapper;
import com.approval.system.mapper.UserPostRow;
import com.approval.system.mapper.UserRoleRow;
import com.approval.system.validation.CredentialPolicy;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class UserService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysUserPostMapper userPostMapper;
    private final SysDepartmentMapper departmentMapper;
    private final SysPostMapper postMapper;
    private final PasswordEncoder passwordEncoder;
    private final PasswordHistoryService passwordHistoryService;
    private final GrantAuthorization grantAuthorization;
    private final SessionInvalidator sessionInvalidator;

    public PageResult<UserView> page(long pageNo, long pageSize, String keyword) {
        LambdaQueryWrapper<SysUser> wrapper = Wrappers.lambdaQuery(SysUser.class);
        if (StringUtils.hasText(keyword)) {
            wrapper.and(q -> q.like(SysUser::getUsername, keyword)
                    .or().like(SysUser::getNickname, keyword)
                    .or().like(SysUser::getEmployeeNo, keyword)
                    .or().like(SysUser::getPhone, keyword));
        }
        wrapper.orderByDesc(SysUser::getId);

        IPage<SysUser> result = userMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        List<Long> userIds = result.getRecords().stream().map(SysUser::getId).toList();
        Map<Long, List<RoleBrief>> rolesByUser = loadRoles(userIds);
        Map<Long, List<Long>> postIdsByUser = new HashMap<>();
        Map<Long, List<String>> postNamesByUser = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (UserPostRow row : userPostMapper.findPostRowsByUserIds(userIds)) {
                postIdsByUser.computeIfAbsent(row.getUserId(), key -> new ArrayList<>()).add(row.getPostId());
                postNamesByUser.computeIfAbsent(row.getUserId(), key -> new ArrayList<>()).add(row.getPostName());
            }
        }
        Map<Long, String> departments = loadDepartments(result.getRecords());

        List<UserView> records = result.getRecords().stream()
                .map(user -> toView(user,
                        rolesByUser.getOrDefault(user.getId(), List.of()),
                        postIdsByUser.getOrDefault(user.getId(), List.of()),
                        postNamesByUser.getOrDefault(user.getId(), List.of()),
                        user.getDeptId() == null ? null : departments.get(user.getDeptId())))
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
        List<Long> postIds = userPostMapper.findPostIdsByUserId(id);
        List<String> postNames = postIds.isEmpty() ? List.of()
                : postMapper.selectBatchIds(postIds).stream().map(com.approval.system.entity.SysPost::getName).toList();
        return toView(user, roles, postIds, postNames, departmentName(user.getDeptId()));
    }

    @Transactional
    public Long create(UserCreateRequest request) {
        if (userMapper.findByUsername(request.username()) != null) {
            throw BusinessException.conflict("用户名已存在");
        }
        CredentialPolicy.validateUsername(request.username());
        CredentialPolicy.validatePassword(request.password(), request.username());
        String nickname = CredentialPolicy.normalizeNickname(request.nickname());
        String employeeNo = normalizeEmployeeNo(request.employeeNo());
        ensureEmployeeNoAvailable(employeeNo, null);
        String email = blankToNull(request.email());
        String phone = blankToNull(request.phone());
        ensureEmailAvailable(email, null);
        ensurePhoneAvailable(phone, null);
        grantAuthorization.assertCanAssignRoles(null, request.roleIds());

        SysUser user = new SysUser();
        user.setUsername(request.username().trim());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setNickname(nickname != null ? nickname : request.username().trim());
        user.setEmployeeNo(employeeNo);
        user.setAvatar(blankToNull(request.avatar()));
        user.setDescription(blankToNull(request.description()));
        user.setEmail(email);
        user.setPhone(phone);
        user.setDeptId(validateDepartment(request.departmentId()));
        user.setStatus(normalizeStatus(request.status()));
        user.setFailedAttempts(0);
        user.setMustChangePassword(false);
        user.setPasswordUpdatedTime(OffsetDateTime.now());
        userMapper.insert(user);
        replaceRoles(user.getId(), request.roleIds());
        replacePosts(user.getId(), request.postIds());
        return user.getId();
    }

    @Transactional
    public void update(Long id, UserUpdateRequest request, Long currentUserId) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BusinessException.notFound("用户不存在");
        }
        assertCanManageAdminAccount(user);
        String employeeNo = normalizeEmployeeNo(request.employeeNo());
        ensureEmployeeNoAvailable(employeeNo, id);
        String email = blankToNull(request.email());
        String phone = blankToNull(request.phone());
        ensureEmailAvailable(email, id);
        ensurePhoneAvailable(phone, id);
        if (request.status() != null && request.status() == 1 && id.equals(currentUserId)) {
            throw new BusinessException("不能停用当前登录账号");
        }

        List<Long> currentRoleIds = userRoleMapper.findRoleIdsByUserId(id);
        List<Long> currentPostIds = userPostMapper.findPostIdsByUserId(id);
        boolean rolesChanged = request.roleIds() != null
                && !sameIds(currentRoleIds, request.roleIds());
        if (rolesChanged) {
            grantAuthorization.assertCanAssignRoles(id, request.roleIds());
        }
        boolean disabling = request.status() != null && request.status() == 1
                && !Integer.valueOf(1).equals(user.getStatus());
        if (disabling && isLastActiveAdmin(user)) {
            throw new BusinessException("系统至少保留一个可用管理员");
        }
        if (rolesChanged && containsAdminRole(currentRoleIds)
                && !containsAdminRole(request.roleIds()) && isLastActiveAdmin(user)) {
            throw new BusinessException("系统至少保留一个可用管理员");
        }

        AuditContext.put("before", userSnapshot(user, currentRoleIds, currentPostIds));
        user.setNickname(CredentialPolicy.normalizeNickname(request.nickname()));
        user.setEmployeeNo(employeeNo);
        user.setAvatar(blankToNull(request.avatar()));
        user.setDescription(blankToNull(request.description()));
        user.setEmail(email);
        user.setPhone(phone);
        user.setDeptId(validateDepartment(request.departmentId()));
        if (request.status() != null) {
            user.setStatus(normalizeStatus(request.status()));
        }
        userMapper.updateById(user);
        if (request.roleIds() != null) {
            replaceRoles(id, request.roleIds());
        }
        if (request.postIds() != null) {
            replacePosts(id, request.postIds());
        }
        AuditContext.put("after", userSnapshot(user,
                request.roleIds() == null ? currentRoleIds : request.roleIds(),
                request.postIds() == null ? currentPostIds : request.postIds()));
        if (rolesChanged || disabling) {
            sessionInvalidator.revokeAllSessions(id);
        }
    }

    private Map<String, Object> userSnapshot(SysUser user, List<Long> roleIds, List<Long> postIds) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("status", user.getStatus());
        snapshot.put("deptId", user.getDeptId());
        snapshot.put("roleIds", roleIds == null ? List.of() : roleIds.stream().distinct().toList());
        snapshot.put("postIds", postIds == null ? List.of() : postIds.stream().distinct().toList());
        return snapshot;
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
        assertCanManageAdminAccount(user);
        if (isLastActiveAdmin(user)) {
            throw new BusinessException("系统至少保留一个可用管理员");
        }
        markDeleted(id, currentUserId);
        userRoleMapper.deleteByUserId(id);
        userPostMapper.deleteByUserId(id);
        sessionInvalidator.revokeAllSessions(id);
    }

    @Transactional
    public void resetPassword(Long id, String rawPassword) {        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BusinessException.notFound("用户不存在");
        }
        assertCanManageAdminAccount(user);
        CredentialPolicy.validatePassword(rawPassword, user.getUsername());
        passwordHistoryService.ensureNotReused(id, rawPassword);
        passwordHistoryService.record(id, user.getPassword());
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        user.setPasswordUpdatedTime(OffsetDateTime.now());
        user.setMustChangePassword(true);
        userMapper.updateById(user);
        sessionInvalidator.revokeAllSessions(id);
    }

    /**
     * 解除登录锁定：显式 set null，避免 MyBatis-Plus NOT_NULL 更新策略把 locked_until 跳过。
     */
    @Transactional
    public void unlock(Long id) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BusinessException.notFound("用户不存在");
        }
        userMapper.update(null, Wrappers.lambdaUpdate(SysUser.class)
                .eq(SysUser::getId, id)
                .set(SysUser::getFailedAttempts, 0)
                .set(SysUser::getLockedUntil, null)
                .set(SysUser::getUpdatedTime, OffsetDateTime.now()));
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
        if (roles.stream().anyMatch(role -> role.getStatus() != null && role.getStatus() != 0)) {
            throw new BusinessException("包含已停用的角色，不能分配");
        }
        distinct.forEach(roleId -> userRoleMapper.insert(userId, roleId));
    }

    @Transactional
    protected void replacePosts(Long userId, List<Long> postIds) {
        userPostMapper.deleteByUserId(userId);
        if (postIds == null || postIds.isEmpty()) {
            return;
        }
        List<Long> distinct = postIds.stream().distinct().toList();
        List<com.approval.system.entity.SysPost> posts = postMapper.selectBatchIds(distinct);
        if (posts.size() != distinct.size()) {
            throw new BusinessException("包含不存在的岗位");
        }
        if (posts.stream().anyMatch(post -> post.getStatus() != null && post.getStatus() != 0)) {
            throw new BusinessException("包含已停用的岗位，不能分配");
        }
        Long actorId = currentActorId();
        distinct.forEach(postId -> userPostMapper.insert(userId, postId, actorId));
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

    private String normalizeEmployeeNo(String employeeNo) {
        if (!StringUtils.hasText(employeeNo)) {
            return null;
        }
        return employeeNo.trim();
    }

    private void ensureEmployeeNoAvailable(String employeeNo, Long excludeId) {
        if (employeeNo == null) {
            return;
        }
        LambdaQueryWrapper<SysUser> wrapper = Wrappers.lambdaQuery(SysUser.class)
                .eq(SysUser::getEmployeeNo, employeeNo);
        if (excludeId != null) {
            wrapper.ne(SysUser::getId, excludeId);
        }
        if (userMapper.selectCount(wrapper) > 0) {
            throw BusinessException.conflict("工号已存在");
        }
    }

    private void ensureEmailAvailable(String email, Long excludeId) {
        if (email == null) {
            return;
        }
        SysUser existing = userMapper.findByEmail(email);
        if (existing != null && !existing.getId().equals(excludeId)) {
            throw BusinessException.conflict("邮箱已被使用");
        }
    }

    private void ensurePhoneAvailable(String phone, Long excludeId) {
        if (phone == null) {
            return;
        }
        SysUser existing = userMapper.findByPhone(phone);
        if (existing != null && !existing.getId().equals(excludeId)) {
            throw BusinessException.conflict("手机号已被使用");
        }
    }

    private void markDeleted(Long id, Long currentUserId) {
        userMapper.update(null, Wrappers.lambdaUpdate(SysUser.class)
                .eq(SysUser::getId, id)
                .set(SysUser::getIsDeleted, true)
                .set(SysUser::getDeletedTime, OffsetDateTime.now())
                .set(SysUser::getDeletedId, currentUserId));
    }

    private Long validateDepartment(Long departmentId) {
        if (departmentId == null) {
            return null;
        }
        var department = departmentMapper.selectById(departmentId);
        if (department == null) {
            throw new BusinessException("部门不存在");
        }
        if (department.getStatus() != null && department.getStatus() != 0) {
            throw new BusinessException("部门已停用，不能分配");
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
                .map(SysUser::getDeptId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>();
        departmentMapper.selectBatchIds(ids).forEach(item -> result.put(item.getId(), item.getName()));
        return result;
    }

    private UserView toView(SysUser user, List<RoleBrief> roles, List<Long> postIds,
                            List<String> postNames, String departmentName) {
        return new UserView(user.getId(), user.getUsername(), user.getNickname(), user.getEmployeeNo(),
                user.getEmail(), user.getPhone(), user.getDeptId(), departmentName, user.getAvatar(),
                user.getDescription(), user.getStatus(),
                Boolean.TRUE.equals(user.getMustChangePassword()),
                roles, postIds, postNames, user.getLastLoginAt(), user.getCreatedTime());
    }

    private String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private boolean sameIds(List<Long> current, List<Long> requested) {
        return new java.util.HashSet<>(current).equals(new java.util.HashSet<>(requested));
    }

    /**
     * 非 ADMIN 不能操作（改资料/改状态/重置密码/删除）系统管理员账号，防止接管。
     */
    private void assertCanManageAdminAccount(SysUser target) {
        LoginUser actor = currentActor();
        if (actor == null) {
            throw new BusinessException("缺少操作人上下文，拒绝操作");
        }
        if (actor.getRoles() != null && actor.getRoles().contains("ADMIN")) {
            return;
        }
        if (userMapper.countActiveAdminRole(target.getId()) > 0) {
            throw new BusinessException("无权操作系统管理员账号");
        }
    }

    /**
     * 目标用户是当前唯一可用的 ADMIN 时，删除/停用/降权都必须拒绝。
     */
    private boolean isLastActiveAdmin(SysUser target) {
        boolean active = Integer.valueOf(0).equals(target.getStatus());
        return active && userMapper.countActiveAdminRole(target.getId()) > 0
                && userMapper.countOtherActiveAdmins(target.getId()) == 0;
    }

    private boolean containsAdminRole(java.util.Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return false;
        }
        return roleMapper.selectBatchIds(roleIds).stream()
                .anyMatch(role -> "ADMIN".equals(role.getCode()));
    }

    private LoginUser currentActor() {
        var authentication = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof LoginUser actor) {
            return actor;
        }
        return null;
    }

    private Long currentActorId() {
        var authentication = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof com.approval.security.LoginUser user) {
            return user.getId();
        }
        return null;
    }
}
