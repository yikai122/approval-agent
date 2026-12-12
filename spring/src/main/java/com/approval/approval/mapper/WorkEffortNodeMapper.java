package com.approval.approval.mapper;

import com.approval.approval.entity.WorkEffortNode;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface WorkEffortNodeMapper extends BaseMapper<WorkEffortNode> {

    @Select("""
            select * from work_effort_node
             where instance_id = #{instanceId}
               and is_deleted = false
             order by length(node_code), node_code, id
            """)
    List<WorkEffortNode> findByInstance(@Param("instanceId") Long instanceId);
}
