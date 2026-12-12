package com.approval.approval.mapper;

import com.approval.approval.entity.OrderItem;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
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

    /**
     * 草稿改明细时先物理删除旧行：uq_order_item_seq_no 覆盖已逻辑删除的行，逻辑删除会撞唯一键。
     */
    @Delete("delete from order_item where change_id = #{changeId}")
    int deleteByChangeId(@Param("changeId") Long changeId);
}
