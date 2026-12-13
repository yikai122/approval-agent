package com.approval.workflow.mapper;

import com.approval.workflow.entity.WorkflowNode;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WorkflowNodeMapper extends BaseMapper<WorkflowNode> {

    @Select("select * from workflow_node where code = #{code} and is_deleted = false")
    WorkflowNode findByCode(@Param("code") String code);
}
