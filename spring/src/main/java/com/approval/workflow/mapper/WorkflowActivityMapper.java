package com.approval.workflow.mapper;

import com.approval.workflow.entity.WorkflowActivity;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface WorkflowActivityMapper extends BaseMapper<WorkflowActivity> {

    @Select("""
            select * from workflow_activity
             where flow_version_id = #{versionId}
               and is_deleted = false
             order by "order", id
            """)
    List<WorkflowActivity> findByVersion(@Param("versionId") Long versionId);

    @Select("""
            select count(*) from workflow_activity
             where node_id = #{nodeId}
               and is_deleted = false
            """)
    int countByNodeId(@Param("nodeId") Long nodeId);
}
