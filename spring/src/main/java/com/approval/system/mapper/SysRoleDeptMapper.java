package com.approval.system.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysRoleDeptMapper {

    @Insert("""
            insert into sys_role_dept (role_id, dept_id, created_id)
            values (#{roleId}, #{deptId}, #{createdId})
            on conflict do nothing
            """)
    int insert(@Param("roleId") Long roleId, @Param("deptId") Long deptId,
               @Param("createdId") Long createdId);

    @Delete("delete from sys_role_dept where role_id = #{roleId}")
    int deleteByRoleId(@Param("roleId") Long roleId);

    @Select("select dept_id from sys_role_dept where role_id = #{roleId} order by dept_id")
    List<Long> findDeptIdsByRoleId(@Param("roleId") Long roleId);

    @Select("select role_id as roleId, dept_id as deptId from sys_role_dept order by role_id, dept_id")
    List<RoleDeptRow> findAllRows();

    @Select("""
            <script>
            select distinct dept_id
              from sys_role_dept
             where role_id in
             <foreach collection="roleIds" item="roleId" open="(" separator="," close=")">#{roleId}</foreach>
            </script>
            """)
    List<Long> findDeptIdsByRoleIds(@Param("roleIds") java.util.Collection<Long> roleIds);
}
