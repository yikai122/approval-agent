package com.approval.system.datascope;

import com.approval.security.LoginUser;
import com.approval.system.entity.SysRole;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysRoleDeptMapper;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysUserMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DataScopeServiceTest {

    @Mock
    private SysUserMapper userMapper;
    @Mock
    private SysRoleMapper roleMapper;
    @Mock
    private SysDepartmentMapper departmentMapper;
    @Mock
    private SysRoleDeptMapper roleDeptMapper;
    @InjectMocks
    private DataScopeService dataScopeService;

    private final LoginUser loginUser = new LoginUser(7L, "alice", "x", "Alice",
            true, true, List.of("MANAGER"), List.of());

    @Test
    void adminScopeIsAllFromRoleDataScope() {
        when(userMapper.selectById(7L)).thenReturn(user(5L));
        when(roleMapper.findActiveRolesByUserId(7L)).thenReturn(List.of(role(1L, "ADMIN", "ALL")));

        DataScope scope = dataScopeService.resolve(loginUser);

        assertThat(scope.type()).isEqualTo(DataScope.Type.ALL);
        assertThat(scope.unrestricted()).isTrue();
    }

    @Test
    void deptAndChildLoadsSubtree() {
        when(userMapper.selectById(7L)).thenReturn(user(5L));
        when(roleMapper.findActiveRolesByUserId(7L))
                .thenReturn(List.of(role(2L, "MANAGER", "DEPT_AND_CHILD")));
        when(departmentMapper.findSubtreeIds(5L)).thenReturn(List.of(5L, 6L));

        DataScope scope = dataScopeService.resolve(loginUser);

        assertThat(scope.type()).isEqualTo(DataScope.Type.DEPT_AND_CHILD);
        assertThat(scope.deptIds()).containsExactlyInAnyOrder(5L, 6L);
    }

    @Test
    void customScopeUnionsRoleDepartments() {
        when(userMapper.selectById(7L)).thenReturn(user(5L));
        when(roleMapper.findActiveRolesByUserId(7L))
                .thenReturn(List.of(role(3L, "AUDITOR", "CUSTOM")));
        when(roleDeptMapper.findDeptIdsByRoleIds(List.of(3L))).thenReturn(List.of(8L, 9L));

        DataScope scope = dataScopeService.resolve(loginUser);

        assertThat(scope.type()).isEqualTo(DataScope.Type.CUSTOM);
        assertThat(scope.canView(99L, 8L)).isTrue();
        assertThat(scope.canView(99L, 7L)).isFalse();
    }

    @Test
    void emptyCustomFallsBackToSelf() {
        when(userMapper.selectById(7L)).thenReturn(user(5L));
        when(roleMapper.findActiveRolesByUserId(7L))
                .thenReturn(List.of(role(3L, "AUDITOR", "CUSTOM")));
        when(roleDeptMapper.findDeptIdsByRoleIds(List.of(3L))).thenReturn(List.of());

        DataScope scope = dataScopeService.resolve(loginUser);

        assertThat(scope.type()).isEqualTo(DataScope.Type.SELF);
        assertThat(scope.canView(7L, null)).isTrue();
    }

    private SysUser user(Long deptId) {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setDeptId(deptId);
        return user;
    }

    private SysRole role(Long id, String code, String dataScope) {
        SysRole role = new SysRole();
        role.setId(id);
        role.setCode(code);
        role.setDataScope(dataScope);
        role.setStatus(0);
        return role;
    }
}
