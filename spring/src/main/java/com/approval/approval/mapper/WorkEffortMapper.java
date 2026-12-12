package com.approval.approval.mapper;

import com.approval.approval.entity.WorkEffort;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WorkEffortMapper extends BaseMapper<WorkEffort> {

    @Select("""
            select * from work_effort
             where order_id = #{orderId}
               and is_deleted = false
            """)
    WorkEffort findByOrderId(@Param("orderId") Long orderId);
}
