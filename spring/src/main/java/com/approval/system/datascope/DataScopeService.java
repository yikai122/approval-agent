package com.approval.system.datascope;

import com.approval.security.LoginUser;
import com.approval.system.entity.SysRole;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysRoleDeptMapper;
import com.approval.system.mapper.SysRoleMapper;
import com.approval.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 解析当前用户的数据范围。
 *
 * <p>只取未删除、启用中的角色；CUSTOM 的部门集合取所有 CUSTOM 角色的并集，
 * 集合为空时退化为 SELF，避免意外放大范围。
 */
@Service
@RequiredArgsConstructor
public class DataScopeService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysDepartmentMapper departmentMapper;
    private final SysRoleDeptMapper roleDeptMapper;

    public DataScope resolve(LoginUser loginUser) {
        Long userId = loginUser.getId();
        SysUser user = userMapper.selectById(userId);
        Long deptId = user == null ? null : user.getDeptId();
        List<SysRole> roles = roleMapper.findActiveRolesByUserId(userId);

        boolean all = roles.stream().anyMatch(role -> "ALL".equals(role.getDataScope()));
        if (all) {
            return new DataScope(DataScope.Type.ALL, userId, deptId, Set.of());
        }

        boolean deptAndChild = roles.stream()
                .anyMatch(role -> "DEPT_AND_CHILD".equals(role.getDataScope()));
        if (deptAndChild && deptId != null) {
            return new DataScope(DataScope.Type.DEPT_AND_CHILD, userId, deptId,
                    Set.copyOf(departmentMapper.findSubtreeIds(deptId)));
        }

        boolean dept = roles.stream().anyMatch(role -> "DEPT".equals(role.getDataScope()));
        if (dept && deptId != null) {
            return new DataScope(DataScope.Type.DEPT, userId, deptId, Set.of(deptId));
        }

        List<Long> customRoleIds = roles.stream()
                .filter(role -> "CUSTOM".equals(role.getDataScope()))
                .map(SysRole::getId)
                .toList();
        if (!customRoleIds.isEmpty()) {
            Set<Long> deptIds = customRoleIds.isEmpty()
                    ? Set.of()
                    : roleDeptMapper.findDeptIdsByRoleIds(customRoleIds).stream()
                    .collect(Collectors.toSet());
            if (!deptIds.isEmpty()) {
                return new DataScope(DataScope.Type.CUSTOM, userId, deptId, deptIds);
            }
        }

        return new DataScope(DataScope.Type.SELF, userId, deptId, Set.of());
    }
}
