package com.approval.reference.mapper;

import com.approval.reference.entity.RefBudget;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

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

    /**
     * 预算下拉用的列表查询：两个过滤条件都可空，空表示不过滤。
     * 参数显式 cast，避免 PostgreSQL 在 null 参数下无法推断类型。
     */
    @Select("""
            select * from approval_ref_budget
             where is_deleted = false
               and status = 0
               and (cast(#{deptId} as bigint) is null or dept_id = cast(#{deptId} as bigint))
               and (cast(#{periodCode} as varchar) is null or period_code = cast(#{periodCode} as varchar))
             order by period_code desc, version_no desc
             limit #{limit}
            """)
    List<RefBudget> listActive(@Param("deptId") Long deptId,
                               @Param("periodCode") String periodCode,
                               @Param("limit") int limit);
}
