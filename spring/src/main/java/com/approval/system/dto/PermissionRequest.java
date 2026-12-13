package com.approval.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PermissionRequest(
        Long parentId,

        @NotBlank(message = "请输入资源名称")
        @Size(max = 128, message = "资源名称过长")
        String name,

        @NotBlank(message = "请选择资源类型")
        @Pattern(regexp = "^(DIR|MENU|BUTTON|API)$", message = "资源类型只能是 DIR/MENU/BUTTON/API")
        String type,

        @Size(max = 128, message = "权限码过长")
        String code,

        @Size(max = 255, message = "路由过长")
        String routePath,

        @Size(max = 255, message = "组件路径过长")
        String component,

        @Size(max = 64, message = "图标过长")
        String icon,

        Boolean visible,

        Integer status,

        @Size(max = 64, message = "模块过长")
        String module,

        @Size(max = 255, message = "说明过长")
        String description,

        Integer sort
) {
}
