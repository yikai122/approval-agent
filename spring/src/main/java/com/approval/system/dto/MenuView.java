package com.approval.system.dto;

import java.util.List;

/**
 * 资源树节点。
 *
 * <p>除展示字段外，必须带 {@code code / visible / status / module / description}，
 * 否则前端"编辑"只能用默认值覆盖，按钮/接口一保存就丢权限码。
 */
public record MenuView(
        Long id,
        Long parentId,
        String name,
        String type,
        String routePath,
        String component,
        String icon,
        Integer sort,
        List<MenuView> children,
        String code,
        Boolean visible,
        Integer status,
        String module,
        String description
) {
}
