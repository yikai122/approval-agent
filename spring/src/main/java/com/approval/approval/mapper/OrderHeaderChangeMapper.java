package com.approval.approval.mapper;

import com.approval.approval.entity.OrderHeaderChange;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OrderHeaderChangeMapper extends BaseMapper<OrderHeaderChange> {

    @Select("""
            select * from order_header_change
             where order_id = #{orderId}
               and is_deleted = false
             order by change_no desc
             limit 1
            """)
    OrderHeaderChange findLatest(@Param("orderId") Long orderId);
}
