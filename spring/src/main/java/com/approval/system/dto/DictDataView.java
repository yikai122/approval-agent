package com.approval.system.dto;

public record DictDataView(
        Long id,
        Long typeId,
        String label,
        String value,
        Integer sort,
        Integer status,
        String description
) {
}
