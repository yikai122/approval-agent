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
             where order_type = #{orderType}
               and status = 0
               and is_deleted = false
            """)
    WorkflowPackage findActiveByOrderType(@Param("orderType") String orderType);

    @Select("""
            select * from workflow_package
             where code = #{code}
               and is_deleted = false
            """)
    WorkflowPackage findByCode(@Param("code") String code);
}
