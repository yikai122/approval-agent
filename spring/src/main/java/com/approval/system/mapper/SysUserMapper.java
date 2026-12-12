package com.approval.system.mapper;

import com.approval.system.entity.SysUser;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    @Select("select * from sys_user where username = #{username} and is_deleted = false")
    SysUser findByUsername(@Param("username") String username);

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
                   updated_time = now()
             where id = #{id}
            """)
    int markLoginSuccess(@Param("id") Long id);

    @Update("""
            update sys_user
               set mfa_enabled = #{enabled},
                   mfa_secret = #{secret},
                   mfa_last_window = null,
                   updated_time = now()
             where id = #{id}
            """)
    int updateMfa(@Param("id") Long id, @Param("enabled") boolean enabled, @Param("secret") String secret);

    @Update("update sys_user set mfa_last_window = #{window}, updated_time = now() where id = #{id}")
    int updateMfaWindow(@Param("id") Long id, @Param("window") long window);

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
}
