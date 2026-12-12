package com.approval.system.mapper;

import com.approval.system.entity.SysDepartment;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysDepartmentMapper extends BaseMapper<SysDepartment> {

    @Select("select * from sys_department where code = #{code} and is_deleted = false")
    SysDepartment findByCode(@Param("code") String code);

    @Select("""
            select count(*)
              from sys_user
             where department_id = #{departmentId}
               and is_deleted = false
            """)
    long countUsers(@Param("departmentId") Long departmentId);
}
