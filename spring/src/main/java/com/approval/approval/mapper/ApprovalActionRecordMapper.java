package com.approval.approval.mapper;

import com.approval.approval.entity.ApprovalActionRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ApprovalActionRecordMapper extends BaseMapper<ApprovalActionRecord> {

    @Select("""
            select * from approval_action_record
             where instance_id = #{instanceId}
               and is_deleted = false
             order by id
            """)
    List<ApprovalActionRecord> findByInstance(@Param("instanceId") Long instanceId);
}
