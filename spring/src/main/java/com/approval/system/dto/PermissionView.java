package com.approval.system.dto;

public record PermissionView(
        Long id,
        Long parentId,
        String code,
        String name,
        String type,
        String routePath,
        String component,
        String icon,
        Boolean visible,
        Integer status,
        String module,
        String description,
        Integer sort
) {
}
