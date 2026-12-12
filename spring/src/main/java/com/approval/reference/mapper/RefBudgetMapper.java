package com.approval.reference.mapper;

import com.approval.reference.entity.RefBudget;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RefBudgetMapper extends BaseMapper<RefBudget> {

    @Select("""
            select * from approval_ref_budget
             where dept_id = #{deptId}
               and period_code = #{periodCode}
               and status = 0
               and is_deleted = false
             order by version_no desc
             limit 1
            """)
    RefBudget findActive(@Param("deptId") Long deptId, @Param("periodCode") String periodCode);
}
