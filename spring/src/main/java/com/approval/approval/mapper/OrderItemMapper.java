package com.approval.approval.mapper;

import com.approval.approval.entity.OrderItem;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OrderItemMapper extends BaseMapper<OrderItem> {

    @Select("""
            select * from order_item
             where change_id = #{changeId}
               and is_deleted = false
             order by seq_no
            """)
    List<OrderItem> findByChange(@Param("changeId") Long changeId);
}
