package com.approval.approval.mapper;

import com.approval.approval.entity.ApprovalNodeInstance;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ApprovalNodeInstanceMapper extends BaseMapper<ApprovalNodeInstance> {

    @Select("""
            select * from approval_node_instance
             where instance_id = #{instanceId}
               and is_deleted = false
             order by length(node_code), node_code, id
            """)
    List<ApprovalNodeInstance> findByInstance(@Param("instanceId") Long instanceId);
}
