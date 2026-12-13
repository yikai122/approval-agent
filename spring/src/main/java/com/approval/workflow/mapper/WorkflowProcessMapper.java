package com.approval.workflow.mapper;

import com.approval.workflow.entity.WorkflowProcess;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WorkflowProcessMapper extends BaseMapper<WorkflowProcess> {

    @Select("""
            select * from workflow_process
             where flow_id = #{flowId}
               and status = 'PUBLISHED'
               and is_deleted = false
             order by version_no desc
             limit 1
            """)
    WorkflowProcess findPublished(@Param("flowId") Long flowId);

    @Select("select coalesce(max(version_no), 0) from workflow_process where flow_id = #{flowId}")
    int maxVersionNo(@Param("flowId") Long flowId);
}
