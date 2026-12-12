package com.approval.approval.mapper;

import com.approval.approval.entity.ApprovalInstance;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ApprovalInstanceMapper extends BaseMapper<ApprovalInstance> {

    @Select("""
            select * from approval_instance
             where request_id = #{requestId}
               and is_deleted = false
            """)
    ApprovalInstance findByRequestId(@Param("requestId") Long requestId);
}
