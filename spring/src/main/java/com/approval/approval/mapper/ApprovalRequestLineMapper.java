package com.approval.approval.mapper;

import com.approval.approval.entity.ApprovalRequestLine;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ApprovalRequestLineMapper extends BaseMapper<ApprovalRequestLine> {

    @Select("""
            select * from approval_request_line
             where request_revision_id = #{revisionId}
               and is_deleted = false
             order by line_no
            """)
    List<ApprovalRequestLine> findByRevision(@Param("revisionId") Long revisionId);
}
