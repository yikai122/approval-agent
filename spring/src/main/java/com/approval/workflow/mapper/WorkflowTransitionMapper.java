package com.approval.workflow.mapper;

import com.approval.workflow.entity.WorkflowTransition;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface WorkflowTransitionMapper extends BaseMapper<WorkflowTransition> {

    @Select("""
            select * from workflow_transition
             where flow_version_id = #{versionId}
               and is_deleted = false
             order by priority, id
            """)
    List<WorkflowTransition> findByVersion(@Param("versionId") Long versionId);

    @Select("""
            select * from workflow_transition
             where flow_version_id = #{versionId}
               and from_node_id = #{fromNodeId}
               and is_deleted = false
             order by priority, id
            """)
    List<WorkflowTransition> findByFrom(@Param("versionId") Long versionId,
                                        @Param("fromNodeId") Long fromNodeId);
}
