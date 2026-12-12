package com.approval.reference.mapper;

import com.approval.reference.entity.RefPolicy;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface RefPolicyMapper extends BaseMapper<RefPolicy> {

    @Select("""
            select * from approval_ref_policy
             where policy_code = #{policyCode}
               and status = 1
               and is_deleted = false
               and effective_from <= #{onDate}
               and (effective_to is null or effective_to >= #{onDate})
             order by version_no desc
            """)
    List<RefPolicy> findEffective(@Param("policyCode") String policyCode,
                                  @Param("onDate") LocalDate onDate);

    @Select("""
            select * from approval_ref_policy
             where is_deleted = false
               and (#{policyCode} is null or policy_code = #{policyCode})
               and effective_from <= #{onDate}
               and (effective_to is null or effective_to >= #{onDate})
             order by policy_code, version_no desc
             limit #{limit}
            """)
    List<RefPolicy> listByCode(@Param("policyCode") String policyCode,
                               @Param("onDate") LocalDate onDate,
                               @Param("limit") int limit);
}
