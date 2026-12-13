package com.approval.system.mapper;

import com.approval.system.entity.SysPasswordHistory;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysPasswordHistoryMapper extends BaseMapper<SysPasswordHistory> {

    @Select("""
            select password_hash
              from sys_password_history
             where user_id = #{userId}
             order by created_time desc, id desc
             limit #{limit}
            """)
    List<String> findRecentHashes(@Param("userId") Long userId, @Param("limit") int limit);
}
