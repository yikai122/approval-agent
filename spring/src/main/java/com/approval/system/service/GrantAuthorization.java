package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.security.LoginUser;
import com.approval.system.entity.SysPermission;
import com.approval.system.entity.SysRole;
import com.approval.system.mapper.SysPermissionMapper;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysRolePermissionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 授权上限：委派管理员不能授出超过自己权限范围的角色或权限码。
 *
 * <p>规则（fail-closed）：
 * <ul>
 *   <li>没有操作人上下文（非 HTTP 会话内的调用）一律拒绝；</li>
 *   <li>ADMIN 角色不受限；</li>
 *   <li>非 ADMIN 不能授予内置角色（ADMIN/MANAGER/FINANCE/STAFF），也不能修改内置角色；</li>
 *   <li>非 ADMIN 不能修改自己的角色（防止自我提权）；</li>
 *   <li>非 ADMIN 只能授予权限码完全落在自己权限集合内的角色；给角色绑定权限码时同理。</li>
 * </ul>
 *
 * <p>为什么不是"按部门范围"：本项目没有二级管理员体系，先堵住提权面；数据范围限制在
 * {@code DataScopeService} 另做。
 */
@Service
@RequiredArgsConstructor
public class GrantAuthorization {

    private static final String ADMIN_ROLE = "ADMIN";
    private static final Set<String> BUILT_IN_CODES = Set.of("ADMIN", "MANAGER", "FINANCE", "STAFF");

    private final SysRoleMapper roleMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;

    /**
     * 校验"给目标用户挂这些角色"是否越权。
     *
     * @param targetUserId 目标用户；新建用户时为 {@code null}
     */
    public void assertCanAssignRoles(Long targetUserId, Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return;
        }
        LoginUser actor = requireActor();
        if (isAdmin(actor)) {
            return;
        }
        if (targetUserId != null && targetUserId.equals(actor.getId())) {
            throw new BusinessException("不能修改自己的角色");
        }
        List<Long> distinct = roleIds.stream().distinct().toList();
        List<SysRole> roles = roleMapper.selectBatchIds(distinct);
        if (roles.size() != distinct.size()) {
            throw new BusinessException("包含不存在的角色");
        }
        Set<String> actorPermissions = Set.copyOf(actor.getPermissions());
        for (SysRole role : roles) {
            if (ADMIN_ROLE.equals(role.getCode()) || Boolean.TRUE.equals(role.getBuiltIn())) {
                throw new BusinessException("无权授予内置角色：" + role.getName());
            }
            for (String code : permissionCodesOf(role.getId())) {
                if (!actorPermissions.contains(code)) {
                    throw new BusinessException("无权授予角色「" + role.getName() + "」：超出你的权限范围");
                }
            }
        }
    }

    /**
     * 校验"给角色绑定这些权限码"是否越权。
     *
     * @param builtIn 目标角色是否内置（内置角色只允许 ADMIN 修改）
     */
    public void assertCanGrantPermissions(Long roleId, boolean builtIn, Collection<Long> permissionIds) {
        if (permissionIds == null) {
            return;
        }
        LoginUser actor = requireActor();
        if (isAdmin(actor)) {
            return;
        }
        if (builtIn) {
            throw new BusinessException("内置角色仅系统管理员可修改");
        }
        List<Long> distinct = permissionIds.stream().distinct().toList();
        List<SysPermission> permissions = permissionMapper.selectBatchIds(distinct);
        if (permissions.size() != distinct.size()) {
            throw new BusinessException("包含不存在的权限");
        }
        Set<String> actorPermissions = Set.copyOf(actor.getPermissions());
        for (SysPermission permission : permissions) {
            if (permission.getCode() != null && !actorPermissions.contains(permission.getCode())) {
                throw new BusinessException("无权授予权限码：" + permission.getCode());
            }
        }
    }

    /**
     * 内置角色的任何写操作都只允许 ADMIN。
     */
    public void assertCanModifyBuiltIn(boolean builtIn) {
        if (!builtIn) {
            return;
        }
        LoginUser actor = requireActor();
        if (!isAdmin(actor)) {
            throw new BusinessException("内置角色仅系统管理员可修改");
        }
    }

    private LoginUser requireActor() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof LoginUser actor) {
            return actor;
        }
        throw new BusinessException("缺少操作人上下文，拒绝授权变更");
    }

    private boolean isAdmin(LoginUser actor) {
        return actor.getRoles() != null && actor.getRoles().contains(ADMIN_ROLE);
    }

    private Set<String> permissionCodesOf(Long roleId) {
        List<Long> permissionIds = rolePermissionMapper.findPermissionIdsByRoleId(roleId);
        if (permissionIds.isEmpty()) {
            return Set.of();
        }
        Set<String> codes = new HashSet<>();
        for (SysPermission permission : permissionMapper.selectBatchIds(permissionIds)) {
            if (permission.getCode() != null) {
                codes.add(permission.getCode());
            }
        }
        return codes;
    }

    /** 供测试与调用方判断内置角色，口径与 {@link RoleService} 保持一致。 */
    static boolean isBuiltInRole(String code) {
        return code != null && BUILT_IN_CODES.contains(code);
    }
}
