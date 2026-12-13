package com.approval.system.mapper;

import com.approval.system.entity.SysUser;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    @Select("select * from sys_user where username = #{username} and is_deleted = false")
    SysUser findByUsername(@Param("username") String username);

    @Select("select * from sys_user where lower(email) = lower(#{email}) and is_deleted = false limit 1")
    SysUser findByEmail(@Param("email") String email);

    @Select("select * from sys_user where phone = #{phone} and is_deleted = false limit 1")
    SysUser findByPhone(@Param("phone") String phone);

    @Update("update sys_user set failed_attempts = failed_attempts + 1, updated_time = now() where id = #{id}")
    int incrementFailedAttempts(@Param("id") Long id);

    @Update("""
            update sys_user
               set locked_until = #{lockedUntil},
                   failed_attempts = 0,
                   updated_time = now()
             where id = #{id}
            """)
    int lockAccount(@Param("id") Long id, @Param("lockedUntil") OffsetDateTime lockedUntil);

    @Update("""
            update sys_user
               set failed_attempts = 0,
                   locked_until = null,
                   last_login_at = now(),
                   last_login_ip = #{ip},
                   updated_time = now()
             where id = #{id}
            """)
    int markLoginSuccess(@Param("id") Long id, @Param("ip") String ip);

    @Select("""
            select u.*
              from sys_user u
              join sys_user_role ur on ur.user_id = u.id
             where ur.role_id = #{roleId}
               and u.status = 0
               and u.is_deleted = false
             order by u.id
             limit 1
            """)
    SysUser findFirstActiveByRoleId(@Param("roleId") Long roleId);

    @Select("""
            select u.*
              from sys_user u
              join sys_user_role ur on ur.user_id = u.id
              join sys_role r on r.id = ur.role_id
             where r.code = 'ADMIN'
               and u.status = 0
               and u.is_deleted = false
             order by u.id
             limit 1
            """)
    SysUser findFirstActiveAdmin();

    @Select("""
            select u.*
              from sys_user u
              join sys_user_role ur on ur.user_id = u.id
             where ur.role_id = #{roleId}
               and u.status = 0
               and u.is_deleted = false
             order by u.id
            """)
    List<SysUser> findActiveByRoleId(@Param("roleId") Long roleId);

    @Select("""
            select * from sys_user
             where dept_id = #{deptId}
               and status = 0
               and is_deleted = false
             order by id
            """)
    List<SysUser> findActiveByDeptId(@Param("deptId") Long deptId);

    /**
     * 目标用户之外的可用管理员数量：用于"至少保留一个可用管理员"判断。
     */
    @Select("""
            select count(distinct u.id)
              from sys_user u
              join sys_user_role ur on ur.user_id = u.id
              join sys_role r on r.id = ur.role_id and r.code = 'ADMIN' and r.is_deleted = false
             where u.status = 0
               and u.is_deleted = false
               and u.id <> #{excludeUserId}
            """)
    long countOtherActiveAdmins(@Param("excludeUserId") Long excludeUserId);

    /**
     * 该用户当前是否持有 ADMIN 角色且处于启用状态。
     */
    @Select("""
            select count(*)
              from sys_user u
              join sys_user_role ur on ur.user_id = u.id
              join sys_role r on r.id = ur.role_id and r.code = 'ADMIN' and r.is_deleted = false
             where u.id = #{userId}
               and u.status = 0
               and u.is_deleted = false
            """)
    long countActiveAdminRole(@Param("userId") Long userId);
}
