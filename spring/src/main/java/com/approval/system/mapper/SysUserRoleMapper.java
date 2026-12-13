package com.approval.system.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysUserRoleMapper {

    @Insert("insert into sys_user_role (user_id, role_id) values (#{userId}, #{roleId}) on conflict do nothing")
    int insert(@Param("userId") Long userId, @Param("roleId") Long roleId);

    @Delete("delete from sys_user_role where user_id = #{userId}")
    int deleteByUserId(@Param("userId") Long userId);

    @Select("select role_id from sys_user_role where user_id = #{userId} order by role_id")
    List<Long> findRoleIdsByUserId(@Param("userId") Long userId);

    @Select("select count(*) from sys_user_role where role_id = #{roleId}")
    long countByRoleId(@Param("roleId") Long roleId);

    @Select("select user_id from sys_user_role where role_id = #{roleId} order by user_id")
    List<Long> findUserIdsByRoleId(@Param("roleId") Long roleId);

    @Select("""
            <script>
            select ur.user_id as userId, r.id as id, r.code as code, r.name as name
              from sys_user_role ur
              join sys_role r on r.id = ur.role_id and r.is_deleted = false
             where ur.user_id in
             <foreach collection="userIds" item="userId" open="(" separator="," close=")">#{userId}</foreach>
             order by ur.user_id, r.id
            </script>
            """)
    java.util.List<UserRoleRow> findRoleRowsByUserIds(@Param("userIds") java.util.Collection<Long> userIds);
}
