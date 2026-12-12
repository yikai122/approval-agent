package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.system.dto.UserCreateRequest;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysUserMapper;
import com.approval.system.mapper.SysUserRoleMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private SysUserMapper userMapper;
    @Mock
    private SysRoleMapper roleMapper;
    @Mock
    private SysUserRoleMapper userRoleMapper;
    @Mock
    private SysDepartmentMapper departmentMapper;
    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;

    @Test
    void rejectsDuplicateUsername() {
        when(userMapper.findByUsername("admin")).thenReturn(new SysUser());

        UserCreateRequest request = new UserCreateRequest(
                "admin", "Admin@12345678", "管理员", null, null, null, 0, List.of());

        assertThatThrownBy(() -> userService.create(request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("用户名已存在");

        verifyNoInteractions(passwordEncoder);
    }
}
