package com.approval.system.mapper;

import com.approval.system.entity.SysDepartment;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysDepartmentMapper extends BaseMapper<SysDepartment> {

    @Select("select * from sys_dept where code = #{code} and is_deleted = false")
    SysDepartment findByCode(@Param("code") String code);

    @Select("""
            select count(*)
              from sys_user
             where dept_id = #{departmentId}
               and is_deleted = false
            """)
    long countUsers(@Param("departmentId") Long departmentId);

    @Select("""
            select count(*)
              from sys_dept
             where parent_id = #{departmentId}
               and is_deleted = false
            """)
    long countChildren(@Param("departmentId") Long departmentId);

    /**
     * 当前部门及全部下级部门 ID，用于 DEPT_AND_CHILD 数据范围。
     */
    @Select("""
            select id
              from sys_dept
             where is_deleted = false
               and (id = #{departmentId}
                 or (',' || ancestors || ',') like ('%,' || #{departmentId} || ',%'))
            """)
    java.util.List<Long> findSubtreeIds(@Param("departmentId") Long departmentId);
}
