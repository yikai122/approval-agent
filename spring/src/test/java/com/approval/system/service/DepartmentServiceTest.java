package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.system.dto.DepartmentRequest;
import com.approval.system.entity.SysDepartment;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysUserMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DepartmentServiceTest {

    @Mock
    private SysDepartmentMapper departmentMapper;
    @Mock
    private SysUserMapper userMapper;
    @InjectMocks
    private DepartmentService departmentService;

    @Test
    void rejectsSelfAsParent() {
        SysDepartment department = department(1L, null);
        when(departmentMapper.selectById(1L)).thenReturn(department);
        when(departmentMapper.findByCode("HQ")).thenReturn(department);

        DepartmentRequest request = new DepartmentRequest("HQ", "总经办", null, 1L, 0, null, null, null, 0);

        assertThatThrownBy(() -> departmentService.update(1L, request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("上级部门不能是自身");
    }

    @Test
    void rejectsDescendantAsParent() {
        SysDepartment current = department(1L, null);
        SysDepartment child = department(3L, 1L);
        when(departmentMapper.selectById(1L)).thenReturn(current);
        when(departmentMapper.findByCode("HQ")).thenReturn(current);
        when(departmentMapper.selectById(3L)).thenReturn(child);

        DepartmentRequest request = new DepartmentRequest("HQ", "总经办", null, 3L, 0, null, null, null, 0);

        assertThatThrownBy(() -> departmentService.update(1L, request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("上级部门不能是自身的下级");
    }

    @Test
    void refusesDeleteWhenChildrenExist() {
        when(departmentMapper.selectById(1L)).thenReturn(department(1L, null));
        when(departmentMapper.countUsers(anyLong())).thenReturn(0L);
        when(departmentMapper.countChildren(anyLong())).thenReturn(1L);

        assertThatThrownBy(() -> departmentService.delete(1L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("子部门");
    }

    @Test
    void refusesManagerFromAnotherDepartment() {
        SysDepartment current = department(1L, null);
        com.approval.system.entity.SysUser manager = new com.approval.system.entity.SysUser();
        manager.setId(9L);
        manager.setStatus(0);
        manager.setDeptId(2L);
        when(departmentMapper.selectById(1L)).thenReturn(current);
        when(departmentMapper.findByCode("HQ")).thenReturn(current);
        when(userMapper.selectById(9L)).thenReturn(manager);

        DepartmentRequest request = new DepartmentRequest("HQ", "总经办", 9L, null, 0, null, null, null, 0);

        assertThatThrownBy(() -> departmentService.update(1L, request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("主管必须属于本部门");
    }

    @Test
    void computesAncestorsAndLevelFromParent() {
        when(departmentMapper.findByCode("PAY")).thenReturn(null);
        SysDepartment parent = department(2L, 1L);
        parent.setAncestors("0,1");
        parent.setLevel(2);
        when(departmentMapper.selectById(2L)).thenReturn(parent);

        DepartmentRequest request = new DepartmentRequest("PAY", "支付组", null, 2L, 0, null, null, null, 1);

        departmentService.create(request);

        org.mockito.ArgumentCaptor<SysDepartment> captor =
                org.mockito.ArgumentCaptor.forClass(SysDepartment.class);
        org.mockito.Mockito.verify(departmentMapper).insert(captor.capture());
        SysDepartment saved = captor.getValue();
        org.assertj.core.api.Assertions.assertThat(saved.getAncestors()).isEqualTo("0,1,2");
        org.assertj.core.api.Assertions.assertThat(saved.getLevel()).isEqualTo(3);
    }

    @Test
    void rejectsDepartmentDeeperThanFiveLevels() {
        when(departmentMapper.findByCode("DEEP")).thenReturn(null);
        SysDepartment parent = department(9L, null);
        parent.setAncestors("0,1,2,3");
        parent.setLevel(5);
        when(departmentMapper.selectById(9L)).thenReturn(parent);

        DepartmentRequest request = new DepartmentRequest("DEEP", "六级部门", null, 9L, 0, null, null, null, 0);

        assertThatThrownBy(() -> departmentService.create(request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("最多支持");
    }

    @Test
    void recomputesAllSiblingsWhenDepartmentMoves() {
        SysDepartment moved = department(1L, null);
        SysDepartment targetParent = department(2L, null);
        SysDepartment siblingA = department(4L, 1L);
        SysDepartment siblingB = department(5L, 1L);
        SysDepartment grandChild = department(6L, 4L);
        when(departmentMapper.selectById(1L)).thenReturn(moved);
        when(departmentMapper.findByCode("HQ")).thenReturn(moved);
        when(departmentMapper.selectById(2L)).thenReturn(targetParent);
        when(departmentMapper.selectList(any())).thenReturn(
                java.util.List.of(moved, targetParent, siblingA, siblingB, grandChild));

        DepartmentRequest request = new DepartmentRequest("HQ", "总经办", null, 2L, 0, null, null, null, 0);
        departmentService.update(1L, request);

        org.mockito.ArgumentCaptor<SysDepartment> captor =
                org.mockito.ArgumentCaptor.forClass(SysDepartment.class);
        org.mockito.Mockito.verify(departmentMapper, org.mockito.Mockito.atLeast(1))
                .updateById(captor.capture());
        java.util.Map<Long, SysDepartment> updated = new java.util.HashMap<>();
        captor.getAllValues().forEach(item -> updated.put(item.getId(), item));

        org.assertj.core.api.Assertions.assertThat(updated.get(1L).getAncestors()).isEqualTo("0,2");
        org.assertj.core.api.Assertions.assertThat(updated.get(1L).getLevel()).isEqualTo(2);
        // 两个兄弟必须拿到同一个父路径，而不是被前一个兄弟"串"成自己的下级
        org.assertj.core.api.Assertions.assertThat(updated.get(4L).getAncestors()).isEqualTo("0,2,1");
        org.assertj.core.api.Assertions.assertThat(updated.get(4L).getLevel()).isEqualTo(3);
        org.assertj.core.api.Assertions.assertThat(updated.get(5L).getAncestors()).isEqualTo("0,2,1");
        org.assertj.core.api.Assertions.assertThat(updated.get(5L).getLevel()).isEqualTo(3);
        org.assertj.core.api.Assertions.assertThat(updated.get(6L).getAncestors()).isEqualTo("0,2,1,4");
        org.assertj.core.api.Assertions.assertThat(updated.get(6L).getLevel()).isEqualTo(4);
    }

    private SysDepartment department(Long id, Long parentId) {
        SysDepartment department = new SysDepartment();
        department.setId(id);
        department.setParentId(parentId);
        department.setCode("HQ");
        department.setName("总经办");
        department.setStatus(0);
        department.setLevel(1);
        department.setAncestors("0");
        return department;
    }
}
