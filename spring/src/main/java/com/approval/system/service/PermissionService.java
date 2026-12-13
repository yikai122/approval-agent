package com.approval.system.service;

import com.approval.auth.SessionInvalidator;
import com.approval.common.BusinessException;
import com.approval.system.dto.MenuView;
import com.approval.system.dto.PermissionRequest;
import com.approval.system.entity.SysPermission;
import com.approval.system.mapper.SysPermissionMapper;
import com.approval.system.mapper.SysRolePermissionMapper;
import com.approval.system.mapper.SysUserRoleMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 资源树：菜单树组装与资源维护。
 *
 * <p>结构：DIR → MENU → MENU → BUTTON/API；DIR/MENU 的 code 为空，
 * BUTTON/API 必须有 code；删除前必须没有子资源与角色绑定。
 */
@Service
@RequiredArgsConstructor
public class PermissionService {

    private static final Set<String> MENU_TYPES = Set.of("DIR", "MENU");
    private static final Set<String> ALL_TYPES = Set.of("DIR", "MENU", "BUTTON", "API");

    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SessionInvalidator sessionInvalidator;

    public List<MenuView> listTree() {
        List<SysPermission> resources = permissionMapper.selectList(
                Wrappers.<SysPermission>lambdaQuery()
                        .orderByAsc(SysPermission::getSort)
                        .orderByAsc(SysPermission::getId));
        return buildTree(resources);
    }

    public List<MenuView> menusForUser(Long userId) {
        List<SysPermission> all = permissionMapper.selectList(
                Wrappers.<SysPermission>lambdaQuery()
                        .in(SysPermission::getType, MENU_TYPES)
                        .eq(SysPermission::getStatus, 0)
                        .eq(SysPermission::getVisible, true)
                        .orderByAsc(SysPermission::getSort)
                        .orderByAsc(SysPermission::getId));
        Map<Long, SysPermission> byId = new HashMap<>();
        all.forEach(item -> byId.put(item.getId(), item));

        Set<Long> granted = new LinkedHashSet<>(permissionMapper.findMenuIdsByUserId(userId));
        Set<Long> withAncestors = new HashSet<>();
        for (Long id : granted) {
            Long cursor = id;
            while (cursor != null && withAncestors.add(cursor)) {
                SysPermission node = byId.get(cursor);
                cursor = node == null ? null : node.getParentId();
            }
        }
        List<SysPermission> visible = all.stream()
                .filter(item -> withAncestors.contains(item.getId()))
                .filter(item -> ancestorsVisible(item, byId))
                .toList();
        return buildTree(visible);
    }

    /**
     * 祖先链上有不可见/停用节点时，整条分支都不下发，避免"子菜单变成根节点"。
     */
    private boolean ancestorsVisible(SysPermission item, Map<Long, SysPermission> byId) {
        Long parentId = item.getParentId();
        int depth = 0;
        while (parentId != null && depth++ < 32) {
            SysPermission parent = byId.get(parentId);
            if (parent == null) {
                return false;
            }
            parentId = parent.getParentId();
        }
        return true;
    }

    @Transactional
    public Long create(PermissionRequest request) {
        SysPermission permission = new SysPermission();
        apply(permission, request, null);
        permissionMapper.insert(permission);
        return permission.getId();
    }

    @Transactional
    public void update(Long id, PermissionRequest request) {
        SysPermission permission = require(id);
        String oldCode = permission.getCode();
        Integer oldStatus = permission.getStatus();
        Boolean oldVisible = permission.getVisible();
        apply(permission, request, id);
        permissionMapper.updateById(permission);
        boolean securityRelevant = !java.util.Objects.equals(oldCode, permission.getCode())
                || !java.util.Objects.equals(oldStatus, permission.getStatus())
                || !java.util.Objects.equals(oldVisible, permission.getVisible());
        if (securityRelevant) {
            revokeBoundRoleUsers(id);
        }
    }

    @Transactional
    public void delete(Long id) {
        require(id);
        long children = permissionMapper.selectCount(Wrappers.lambdaQuery(SysPermission.class)
                .eq(SysPermission::getParentId, id));
        if (children > 0) {
            throw BusinessException.conflict("存在子资源，不能删除");
        }
        if (rolePermissionMapper.countByPermissionId(id) > 0) {
            throw BusinessException.conflict("已有角色绑定该资源，不能删除");
        }
        permissionMapper.update(null, Wrappers.lambdaUpdate(SysPermission.class)
                .eq(SysPermission::getId, id)
                .set(SysPermission::getIsDeleted, true)
                .set(SysPermission::getDeletedTime, OffsetDateTime.now()));
    }

    private void apply(SysPermission permission, PermissionRequest request, Long currentId) {
        String type = request.type();
        if (!ALL_TYPES.contains(type)) {
            throw new BusinessException("资源类型不合法");
        }
        SysPermission parent = resolveParent(request.parentId(), currentId, type);
        String code = StringUtils.hasText(request.code()) ? request.code().trim() : null;
        String routePath = StringUtils.hasText(request.routePath()) ? request.routePath().trim() : null;

        if (MENU_TYPES.contains(type)) {
            code = null;
        } else if (code == null) {
            throw new BusinessException("BUTTON / API 必须填写权限码");
        } else if (!code.matches("^[a-z][a-z0-9-]*(:[a-z0-9-]+)+$")) {
            throw new BusinessException("权限码格式应为 module:resource:action");
        }
        if ("MENU".equals(type)) {
            if (routePath == null || !routePath.startsWith("/")) {
                throw new BusinessException("MENU 必须填写以 / 开头的路由");
            }
        } else {
            routePath = null;
        }

        ensureCodeAvailable(code, currentId);
        ensureRouteAvailable(routePath, currentId);

        permission.setParentId(parent == null ? null : parent.getId());
        permission.setName(request.name());
        permission.setType(type);
        permission.setCode(code);
        permission.setRoutePath(routePath);
        permission.setComponent(request.component());
        permission.setIcon(request.icon());
        // 编辑时未传 visible/status 表示保持原值，避免把停用/隐藏的资源"改活"
        permission.setVisible(request.visible() == null
                ? !Boolean.FALSE.equals(permission.getVisible())
                : request.visible());
        permission.setStatus(request.status() == null
                ? (permission.getStatus() == null ? 0 : permission.getStatus())
                : normalizeStatus(request.status()));
        permission.setModule(request.module());
        permission.setDescription(request.description());
        permission.setSort(request.sort() == null ? 0 : request.sort());
    }

    private SysPermission resolveParent(Long parentId, Long currentId, String type) {
        if ("DIR".equals(type)) {
            return null;
        }
        if (parentId == null) {
            if ("MENU".equals(type)) {
                return null;
            }
            throw new BusinessException("BUTTON / API 必须挂在菜单下");
        }
        if (parentId.equals(currentId)) {
            throw new BusinessException("上级资源不能是自身");
        }
        SysPermission parent = require(parentId);
        if ("MENU".equals(type) && !MENU_TYPES.contains(parent.getType())) {
            throw new BusinessException("菜单只能挂在目录或菜单下");
        }
        if (("BUTTON".equals(type) || "API".equals(type)) && !"MENU".equals(parent.getType())) {
            throw new BusinessException("按钮 / 接口只能挂在菜单下");
        }
        if (currentId != null) {
            ensureNoCycle(parentId, currentId);
        }
        return parent;
    }

    private void ensureNoCycle(Long parentId, Long currentId) {
        Long cursor = parentId;
        for (int depth = 0; depth < 32 && cursor != null; depth++) {
            if (cursor.equals(currentId)) {
                throw new BusinessException("上级资源不能是自身的下级");
            }
            SysPermission node = permissionMapper.selectById(cursor);
            cursor = node == null ? null : node.getParentId();
        }
        if (cursor != null) {
            throw new BusinessException("资源层级过深或存在环");
        }
    }

    private void ensureCodeAvailable(String code, Long excludeId) {
        if (code == null) {
            return;
        }
        var wrapper = Wrappers.lambdaQuery(SysPermission.class).eq(SysPermission::getCode, code);
        if (excludeId != null) {
            wrapper.ne(SysPermission::getId, excludeId);
        }
        if (permissionMapper.selectCount(wrapper) > 0) {
            throw BusinessException.conflict("权限码已存在");
        }
    }

    private void ensureRouteAvailable(String routePath, Long excludeId) {
        if (routePath == null) {
            return;
        }
        var wrapper = Wrappers.lambdaQuery(SysPermission.class).eq(SysPermission::getRoutePath, routePath);
        if (excludeId != null) {
            wrapper.ne(SysPermission::getId, excludeId);
        }
        if (permissionMapper.selectCount(wrapper) > 0) {
            throw BusinessException.conflict("路由已存在");
        }
    }

    private SysPermission require(Long id) {
        SysPermission permission = permissionMapper.selectById(id);
        if (permission == null) {
            throw BusinessException.notFound("资源不存在");
        }
        return permission;
    }

    /**
     * 权限码/状态/可见性变化会影响已绑定角色的授权，让这些角色下的用户重新登录。
     */
    private void revokeBoundRoleUsers(Long permissionId) {
        java.util.Set<Long> userIds = new java.util.LinkedHashSet<>();
        for (Long roleId : rolePermissionMapper.findRoleIdsByPermissionId(permissionId)) {
            userIds.addAll(userRoleMapper.findUserIdsByRoleId(roleId));
        }
        userIds.forEach(sessionInvalidator::revokeAllSessions);
    }

    private int normalizeStatus(Integer status) {
        if (status != 0 && status != 1) {
            throw new BusinessException("状态取值只能是 0 或 1");
        }
        return status;
    }

    private List<MenuView> buildTree(List<SysPermission> resources) {
        Map<Long, List<SysPermission>> children = new HashMap<>();
        List<SysPermission> roots = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        resources.forEach(item -> ids.add(item.getId()));
        for (SysPermission item : resources) {
            if (item.getParentId() == null || !ids.contains(item.getParentId())) {
                roots.add(item);
            } else {
                children.computeIfAbsent(item.getParentId(), key -> new ArrayList<>()).add(item);
            }
        }
        Comparator<SysPermission> order = Comparator
                .comparing((SysPermission item) -> item.getSort() == null ? 0 : item.getSort())
                .thenComparing(SysPermission::getId);
        roots.sort(order);
        return roots.stream().map(root -> toView(root, children, order)).toList();
    }

    private MenuView toView(SysPermission node, Map<Long, List<SysPermission>> children,
                            Comparator<SysPermission> order) {
        List<SysPermission> childNodes = children.getOrDefault(node.getId(), List.of()).stream()
                .sorted(order)
                .toList();
        List<MenuView> childViews = childNodes.stream()
                .map(child -> toView(child, children, order))
                .toList();
        return new MenuView(node.getId(), node.getParentId(), node.getName(), node.getType(),
                node.getRoutePath(), node.getComponent(), node.getIcon(), node.getSort(), childViews,
                node.getCode(), node.getVisible(), node.getStatus(), node.getModule(), node.getDescription());
    }
}
