package com.approval.config;

import com.approval.common.BaseEntity;
import com.approval.security.LoginUser;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 公共字段自动填充：uuid、软删除标记、创建/更新时间与操作人。
 */
@Component
public class AuditFieldHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        if (!(metaObject.getOriginalObject() instanceof BaseEntity)) {
            return;
        }
        OffsetDateTime now = OffsetDateTime.now();
        Long userId = currentUserId();

        strictInsertFill(metaObject, "uuid", String.class, UUID.randomUUID().toString());
        strictInsertFill(metaObject, "isDeleted", Boolean.class, false);
        strictInsertFill(metaObject, "createdTime", OffsetDateTime.class, now);
        strictInsertFill(metaObject, "updatedTime", OffsetDateTime.class, now);
        strictInsertFill(metaObject, "createdId", Long.class, userId);
        strictInsertFill(metaObject, "updatedId", Long.class, userId);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        if (!(metaObject.getOriginalObject() instanceof BaseEntity)) {
            return;
        }
        strictUpdateFill(metaObject, "updatedTime", OffsetDateTime.class, OffsetDateTime.now());
        strictUpdateFill(metaObject, "updatedId", Long.class, currentUserId());
    }

    private Long currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof LoginUser user) {
            return user.getId();
        }
        return null;
    }
}
