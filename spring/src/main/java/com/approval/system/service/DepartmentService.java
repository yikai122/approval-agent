package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.system.dto.DepartmentRequest;
import com.approval.system.dto.DepartmentView;
import com.approval.system.entity.SysDepartment;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysDepartmentMapper;
import com.approval.system.mapper.SysUserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DepartmentService {

    private final SysDepartmentMapper departmentMapper;
    private final SysUserMapper userMapper;

    public List<DepartmentView> list() {
        List<SysDepartment> departments = departmentMapper.selectList(
                Wrappers.lambdaQuery(SysDepartment.class)
                        .orderByAsc(SysDepartment::getOrder)
                        .orderByAsc(SysDepartment::getId));
        Map<Long, SysUser> managers = loadManagers(departments);
        return departments.stream()
                .map(department -> toView(department, managers.get(department.getManagerId())))
                .toList();
    }

    @Transactional
    public Long create(DepartmentRequest request) {
        if (departmentMapper.findByCode(request.code()) != null) {
            throw BusinessException.conflict("部门编码已存在");
        }
        SysDepartment department = new SysDepartment();
        apply(department, request);
        departmentMapper.insert(department);
        return department.getId();
    }

    @Transactional
    public void update(Long id, DepartmentRequest request) {
        SysDepartment department = require(id);
        SysDepartment sameCode = departmentMapper.findByCode(request.code());
        if (sameCode != null && !sameCode.getId().equals(id)) {
            throw BusinessException.conflict("部门编码已存在");
        }
        apply(department, request);
        departmentMapper.updateById(department);
    }

    @Transactional
    public void delete(Long id) {
        require(id);
        if (departmentMapper.countUsers(id) > 0) {
            throw BusinessException.conflict("部门下仍有用户，不能删除");
        }
        departmentMapper.update(null, Wrappers.lambdaUpdate(SysDepartment.class)
                .eq(SysDepartment::getId, id)
                .set(SysDepartment::getIsDeleted, true)
                .set(SysDepartment::getDeletedTime, java.time.OffsetDateTime.now()));
    }

    public SysDepartment require(Long id) {
        SysDepartment department = departmentMapper.selectById(id);
        if (department == null) {
            throw BusinessException.notFound("部门不存在");
        }
        return department;
    }

    private void apply(SysDepartment department, DepartmentRequest request) {
        department.setCode(request.code());
        department.setName(request.name());
        department.setManagerId(request.managerId());
        department.setDescription(request.description());
        department.setOrder(request.order() == null ? 0 : request.order());
        if (request.managerId() != null) {
            SysUser manager = userMapper.selectById(request.managerId());
            if (manager == null) {
                throw new BusinessException("指定的主管不存在");
            }
        }
    }

    private Map<Long, SysUser> loadManagers(List<SysDepartment> departments) {
        List<Long> managerIds = departments.stream()
                .map(SysDepartment::getManagerId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (managerIds.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(managerIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity()));
    }

    private DepartmentView toView(SysDepartment department, SysUser manager) {
        return new DepartmentView(
                department.getId(),
                department.getCode(),
                department.getName(),
                department.getManagerId(),
                manager == null ? null : manager.getNickname() != null
                        ? manager.getNickname() : manager.getUsername(),
                department.getDescription(),
                department.getOrder(),
                departmentMapper.countUsers(department.getId()),
                department.getCreatedTime());
    }
}
