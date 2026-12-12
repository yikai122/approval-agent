package com.approval.approval.mapper;

import com.approval.approval.entity.ApprovalRequestRevision;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ApprovalRequestRevisionMapper extends BaseMapper<ApprovalRequestRevision> {

    @Select("""
            select * from approval_request_revision
             where request_id = #{requestId}
               and is_deleted = false
             order by revision_no desc
             limit 1
            """)
    ApprovalRequestRevision findLatest(@Param("requestId") Long requestId);
}
