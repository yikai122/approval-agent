package com.approval.system.mapper;

import com.approval.system.entity.SysRole;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysRoleMapper extends BaseMapper<SysRole> {

    @Select("""
            select r.code
              from sys_role r
              join sys_user_roles ur on ur.role_id = r.id
             where ur.user_id = #{userId} and r.is_deleted = false
            """)
    List<String> findRoleCodesByUserId(@Param("userId") Long userId);

    @Select("""
            select r.*
              from sys_role r
              join sys_user_roles ur on ur.role_id = r.id
             where ur.user_id = #{userId} and r.is_deleted = false
             order by r.id
            """)
    List<SysRole> findRolesByUserId(@Param("userId") Long userId);

    @Select("""
            select distinct p.code
              from sys_permission p
              join sys_role_permissions rp on rp.permission_id = p.id
              join sys_user_roles ur on ur.role_id = rp.role_id
              join sys_role r on r.id = rp.role_id and r.is_deleted = false
             where ur.user_id = #{userId}
            """)
    List<String> findPermissionCodesByUserId(@Param("userId") Long userId);
}
