package com.approval.auth.mapper;

import com.approval.auth.entity.SysUserSession;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface SysUserSessionMapper extends BaseMapper<SysUserSession> {

    @Select("select * from sys_user_session where session_id_hash = #{hash}")
    SysUserSession findBySessionIdHash(@Param("hash") String hash);

    @Select("""
            select s.uuid, s.user_id as userId, u.username, s.ip, s.user_agent as userAgent,
                   s.login_time as loginTime, s.last_access_time as lastAccessTime, s.expires_time as expiresTime
              from sys_user_session s
              join sys_user u on u.id = s.user_id
             where s.revoked_time is null
               and s.expires_time > now()
             order by s.login_time desc
            """)
    List<ActiveSessionRow> listActive();

    @Update("""
            update sys_user_session
               set revoked_time = #{time}, revoked_by = #{actorId}
             where session_id_hash = #{hash} and revoked_time is null
            """)
    int revokeByHash(@Param("hash") String hash, @Param("actorId") Long actorId,
                     @Param("time") OffsetDateTime time);

    @Update("""
            update sys_user_session
               set revoked_time = #{time}, revoked_by = #{actorId}
             where uuid = #{uuid} and revoked_time is null
            """)
    int revokeByUuid(@Param("uuid") String uuid, @Param("actorId") Long actorId,
                     @Param("time") OffsetDateTime time);

    @Update("""
            update sys_user_session
               set revoked_time = #{time}, revoked_by = #{actorId}
             where user_id = #{userId}
               and session_id_hash <> #{keepHash}
               and revoked_time is null
            """)
    int revokeOthers(@Param("userId") Long userId, @Param("keepHash") String keepHash,
                     @Param("actorId") Long actorId, @Param("time") OffsetDateTime time);

    @Update("""
            update sys_user_session
               set revoked_time = #{time}, revoked_by = #{actorId}
              where user_id = #{userId}
                and revoked_time is null
            """)
    int revokeAllForUser(@Param("userId") Long userId, @Param("actorId") Long actorId,
                         @Param("time") OffsetDateTime time);

    @Update("""
            update sys_user_session
               set last_access_time = #{time}
             where session_id_hash = #{hash}
               and revoked_time is null
            """)
    int touchLastAccess(@Param("hash") String hash, @Param("time") OffsetDateTime time);
}
