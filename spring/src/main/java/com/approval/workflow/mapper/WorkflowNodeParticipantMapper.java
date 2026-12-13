package com.approval.workflow.mapper;

import com.approval.workflow.entity.WorkflowNodeParticipant;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface WorkflowNodeParticipantMapper extends BaseMapper<WorkflowNodeParticipant> {

    @Select("""
            select * from workflow_node_participant
             where node_id = #{nodeId}
               and status = 0
               and is_deleted = false
             order by priority, id
            """)
    List<WorkflowNodeParticipant> findByNode(@Param("nodeId") Long nodeId);
}
