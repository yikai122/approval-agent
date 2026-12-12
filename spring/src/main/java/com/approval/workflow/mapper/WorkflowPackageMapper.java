package com.approval.workflow.mapper;

import com.approval.workflow.entity.WorkflowPackage;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WorkflowPackageMapper extends BaseMapper<WorkflowPackage> {

    @Select("""
            select * from workflow_package
             where request_type = #{requestType}
               and status = 0
               and is_deleted = false
            """)
    WorkflowPackage findActiveByRequestType(@Param("requestType") String requestType);

    @Select("""
            select * from workflow_package
             where code = #{code}
               and is_deleted = false
            """)
    WorkflowPackage findByCode(@Param("code") String code);
}
