package com.approval.approval.mapper;

import com.approval.approval.entity.WorkEffortPartyAssignment;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface WorkEffortPartyAssignmentMapper extends BaseMapper<WorkEffortPartyAssignment> {

    @Select("""
            select * from work_effort_party_assignment
             where node_instance_id = #{nodeInstanceId}
               and is_deleted = false
             order by id
            """)
    List<WorkEffortPartyAssignment> findByNode(@Param("nodeInstanceId") Long nodeInstanceId);

    @Select("""
            select * from work_effort_party_assignment
             where assignee_user_id = #{assigneeId}
               and status in ('APPROVED', 'REJECTED', 'RETURNED', 'DONE', 'CLOSED')
               and is_deleted = false
            """)
    List<WorkEffortPartyAssignment> findByAssigneeDone(@Param("assigneeId") Long assigneeId);

    @Select("""
            select * from work_effort_party_assignment
             where instance_id = #{instanceId}
               and is_deleted = false
             order by id
            """)
    List<WorkEffortPartyAssignment> findByInstance(@Param("instanceId") Long instanceId);

    @Select("""
            select * from work_effort_party_assignment
             where node_instance_id = #{nodeInstanceId}
               and assignee_user_id = #{assigneeId}
               and status = 'PENDING'
               and is_deleted = false
            """)
    WorkEffortPartyAssignment findPending(@Param("nodeInstanceId") Long nodeInstanceId,
                                          @Param("assigneeId") Long assigneeId);
}
