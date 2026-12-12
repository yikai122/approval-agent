package com.approval.reference.mapper;

import com.approval.reference.entity.RefVendor;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface RefVendorMapper extends BaseMapper<RefVendor> {

    @Select("""
            select * from approval_ref_vendor
             where normalized_name = #{normalizedName}
               and status = 0
               and is_deleted = false
            """)
    List<RefVendor> findActiveByNormalizedName(@Param("normalizedName") String normalizedName);

    @Select("""
            select * from approval_ref_vendor
             where is_deleted = false
               and (#{keyword} is null or name ilike '%' || #{keyword} || '%')
             order by name
             limit #{limit}
            """)
    List<RefVendor> listByKeyword(@Param("keyword") String keyword, @Param("limit") int limit);
}
