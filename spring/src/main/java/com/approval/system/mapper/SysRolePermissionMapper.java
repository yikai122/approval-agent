package com.approval.system.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysRolePermissionMapper {

    @Insert("insert into sys_role_permission (role_id, permission_id) values (#{roleId}, #{permissionId}) on conflict do nothing")
    int insert(@Param("roleId") Long roleId, @Param("permissionId") Long permissionId);

    @Delete("delete from sys_role_permission where role_id = #{roleId}")
    int deleteByRoleId(@Param("roleId") Long roleId);

    @Select("select permission_id from sys_role_permission where role_id = #{roleId} order by permission_id")
    List<Long> findPermissionIdsByRoleId(@Param("roleId") Long roleId);

    @Select("select role_id as roleId, permission_id as permissionId from sys_role_permission order by role_id, permission_id")
    List<RolePermissionRow> findAllRows();

    @Select("select count(*) from sys_role_permission where permission_id = #{permissionId}")
    long countByPermissionId(@Param("permissionId") Long permissionId);

    @Select("select role_id from sys_role_permission where permission_id = #{permissionId} order by role_id")
    List<Long> findRoleIdsByPermissionId(@Param("permissionId") Long permissionId);
}
