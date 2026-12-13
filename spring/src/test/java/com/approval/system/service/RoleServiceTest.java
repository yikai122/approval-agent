package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.system.dto.RoleRequest;
import com.approval.system.entity.SysRole;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysPermissionMapper;
import com.approval.system.mapper.SysRoleDeptMapper;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysRolePermissionMapper;
import com.approval.system.mapper.SysUserRoleMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RoleServiceTest {

    @Mock
    private SysRoleMapper roleMapper;
    @Mock
    private SysPermissionMapper permissionMapper;
    @Mock
    private SysRolePermissionMapper rolePermissionMapper;
    @Mock
    private SysRoleDeptMapper roleDeptMapper;
    @Mock
    private SysDepartmentMapper departmentMapper;
    @Mock
    private SysUserRoleMapper userRoleMapper;
    @InjectMocks
    private RoleService roleService;

    @Test
    void customDataScopeRequiresDepartments() {
        when(roleMapper.selectCount(any())).thenReturn(0L);
        RoleRequest request = new RoleRequest("AUDIT", "审计员", null, 0, 0, "CUSTOM",
                List.of(), List.of());

        assertThatThrownBy(() -> roleService.create(request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("至少选择一个部门");
    }

    @Test
    void builtInAdminCannotBeDisabled() {
        SysRole admin = new SysRole();
        admin.setId(1L);
        admin.setCode("ADMIN");
        admin.setStatus(0);
        admin.setBuiltIn(true);
        admin.setDataScope("ALL");
        when(roleMapper.selectById(1L)).thenReturn(admin);

        RoleRequest request = new RoleRequest("ADMIN", "系统管理员", null, 1, 0, "ALL", null, null);

        assertThatThrownBy(() -> roleService.update(1L, request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可停用");
    }
}
