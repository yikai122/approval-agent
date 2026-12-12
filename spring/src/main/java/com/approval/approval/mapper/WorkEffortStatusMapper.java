package com.approval.approval.mapper;

import com.approval.approval.entity.WorkEffortStatus;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface WorkEffortStatusMapper extends BaseMapper<WorkEffortStatus> {

    @Select("""
            select * from work_effort_status
             where instance_id = #{instanceId}
               and is_deleted = false
             order by id
            """)
    List<WorkEffortStatus> findByInstance(@Param("instanceId") Long instanceId);
}
