package com.approval.system.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface SysUserPostMapper {

    @Insert("""
            insert into sys_user_post (user_id, post_id, created_id)
            values (#{userId}, #{postId}, #{createdId})
            on conflict do nothing
            """)
    int insert(@Param("userId") Long userId, @Param("postId") Long postId,
               @Param("createdId") Long createdId);

    @Delete("delete from sys_user_post where user_id = #{userId}")
    int deleteByUserId(@Param("userId") Long userId);

    @Select("select post_id from sys_user_post where user_id = #{userId} order by post_id")
    List<Long> findPostIdsByUserId(@Param("userId") Long userId);

    @Select("select count(*) from sys_user_post where post_id = #{postId}")
    long countByPostId(@Param("postId") Long postId);

    @Select("""
            <script>
            select up.user_id as userId, p.id as postId, p.name as postName
              from sys_user_post up
              join sys_post p on p.id = up.post_id and p.is_deleted = false
             where up.user_id in
             <foreach collection="userIds" item="userId" open="(" separator="," close=")">#{userId}</foreach>
             order by up.user_id, p.sort, p.id
            </script>
            """)
    List<UserPostRow> findPostRowsByUserIds(@Param("userIds") Collection<Long> userIds);
}
