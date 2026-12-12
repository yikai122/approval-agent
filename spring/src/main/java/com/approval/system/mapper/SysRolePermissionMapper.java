package com.approval.system.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysRolePermissionMapper {

    @Insert("insert into sys_role_permissions (role_id, permission_id) values (#{roleId}, #{permissionId}) on conflict do nothing")
    int insert(@Param("roleId") Long roleId, @Param("permissionId") Long permissionId);

    @Delete("delete from sys_role_permissions where role_id = #{roleId}")
    int deleteByRoleId(@Param("roleId") Long roleId);

    @Select("select permission_id from sys_role_permissions where role_id = #{roleId} order by permission_id")
    List<Long> findPermissionIdsByRoleId(@Param("roleId") Long roleId);

    @Select("select role_id as roleId, permission_id as permissionId from sys_role_permissions order by role_id, permission_id")
    List<RolePermissionRow> findAllRows();
}
