package com.approval.approval.mapper;

import com.approval.approval.entity.ApprovalStep;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ApprovalStepMapper extends BaseMapper<ApprovalStep> {

    @Select("select * from approval_step where request_id = #{requestId} order by step_no")
    List<ApprovalStep> findByRequest(@Param("requestId") Long requestId);

    @Select("""
            select *
              from approval_step
             where request_id = #{requestId}
               and status = 'PENDING'
             order by step_no
             limit 1
            """)
    ApprovalStep findNextPending(@Param("requestId") Long requestId);
}
