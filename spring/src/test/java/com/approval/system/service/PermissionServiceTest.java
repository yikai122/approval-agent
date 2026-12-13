package com.approval.system.service;

import com.approval.system.dto.MenuView;
import com.approval.system.entity.SysPermission;
import com.approval.system.mapper.SysPermissionMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PermissionServiceTest {

    @Mock
    private SysPermissionMapper permissionMapper;
    @InjectMocks
    private PermissionService permissionService;

    @Test
    void userMenusIncludeAncestorsOnly() {
        SysPermission root = menu(1L, null, "系统管理", "DIR", "/system");
        SysPermission users = menu(2L, 1L, "用户管理", "MENU", "/system/users");
        SysPermission roles = menu(3L, 1L, "角色管理", "MENU", "/system/roles");
        when(permissionMapper.selectList(any())).thenReturn(List.of(root, users, roles));
        when(permissionMapper.findMenuIdsByUserId(9L)).thenReturn(List.of(2L));

        List<MenuView> tree = permissionService.menusForUser(9L);

        assertThat(tree).hasSize(1);
        assertThat(tree.get(0).name()).isEqualTo("系统管理");
        assertThat(tree.get(0).children()).extracting(MenuView::name).containsExactly("用户管理");
    }

    @Test
    void managementTreeKeepsAllResources() {
        SysPermission root = menu(1L, null, "系统管理", "DIR", "/system");
        SysPermission users = menu(2L, 1L, "用户管理", "MENU", "/system/users");
        when(permissionMapper.selectList(any())).thenReturn(List.of(root, users));

        List<MenuView> tree = permissionService.listTree();

        assertThat(tree).hasSize(1);
        assertThat(tree.get(0).children()).hasSize(1);
    }

    private SysPermission menu(Long id, Long parentId, String name, String type, String route) {
        SysPermission permission = new SysPermission();
        permission.setId(id);
        permission.setParentId(parentId);
        permission.setName(name);
        permission.setType(type);
        permission.setRoutePath(route);
        permission.setStatus(0);
        permission.setVisible(true);
        permission.setSort(0);
        return permission;
    }
}
