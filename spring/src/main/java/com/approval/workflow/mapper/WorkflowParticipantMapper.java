package com.approval.workflow.mapper;

import com.approval.workflow.entity.WorkflowParticipant;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface WorkflowParticipantMapper extends BaseMapper<WorkflowParticipant> {

    @Select("""
            select * from workflow_participant
             where node_definition_id = #{nodeId}
               and status = 0
               and is_deleted = false
             order by priority, id
            """)
    List<WorkflowParticipant> findByNode(@Param("nodeId") Long nodeId);
}
