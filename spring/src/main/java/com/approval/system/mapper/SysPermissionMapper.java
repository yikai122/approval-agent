package com.approval.system.mapper;

import com.approval.system.entity.SysPermission;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysPermissionMapper extends BaseMapper<SysPermission> {

    /**
     * 用户通过有效角色直接绑定到的 DIR / MENU 资源。
     */
    @Select("""
            select distinct p.id
              from sys_permission p
              join sys_role_permission rp on rp.permission_id = p.id
              join sys_user_role ur on ur.role_id = rp.role_id
              join sys_role r on r.id = rp.role_id and r.is_deleted = false and r.status = 0
             where ur.user_id = #{userId}
               and p.is_deleted = false
               and p.status = 0
               and p.type in ('DIR', 'MENU')
            """)
    List<Long> findMenuIdsByUserId(@Param("userId") Long userId);
}
