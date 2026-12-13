package com.approval.system.controller;

import com.approval.audit.Audit;
import com.approval.common.ApiResponse;
import com.approval.common.PageResult;
import com.approval.system.dto.DictDataRequest;
import com.approval.system.dto.DictDataView;
import com.approval.system.dto.DictTypeRequest;
import com.approval.system.dto.DictTypeView;
import com.approval.system.service.DictService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/system/dicts")
@RequiredArgsConstructor
public class DictController {

    private final DictService dictService;

    @GetMapping("/types")
    @PreAuthorize("hasAuthority('system:dict:list')")
    public ApiResponse<PageResult<DictTypeView>> pageTypes(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(dictService.pageTypes(Math.max(page, 1), Math.min(Math.max(size, 1), 100), keyword));
    }

    @GetMapping("/types/options")
    @PreAuthorize("hasAnyAuthority('system:dict:list', 'system:role:list')")
    public ApiResponse<List<DictTypeView>> typeOptions() {
        return ApiResponse.ok(dictService.listTypes());
    }

    @GetMapping("/types/{id}/data")
    @PreAuthorize("hasAuthority('system:dict:list')")
    public ApiResponse<List<DictDataView>> listData(@PathVariable Long id) {
        return ApiResponse.ok(dictService.listData(id));
    }

    @PostMapping("/types")
    @PreAuthorize("hasAuthority('system:dict:create')")
    @Audit(eventType = "DICT_TYPE_CREATED", module = "数据字典", action = "新增字典类型",
            targetType = "DICT_TYPE", targetId = "#result")
    public ApiResponse<Long> createType(@Valid @RequestBody DictTypeRequest request) {
        return ApiResponse.ok(dictService.createType(request));
    }

    @PutMapping("/types/{id}")
    @PreAuthorize("hasAuthority('system:dict:update')")
    @Audit(eventType = "DICT_TYPE_UPDATED", module = "数据字典", action = "修改字典类型",
            targetType = "DICT_TYPE", targetId = "#id")
    public ApiResponse<Void> updateType(@PathVariable Long id, @Valid @RequestBody DictTypeRequest request) {
        dictService.updateType(id, request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/types/{id}")
    @PreAuthorize("hasAuthority('system:dict:delete')")
    @Audit(eventType = "DICT_TYPE_DELETED", module = "数据字典", action = "删除字典类型",
            targetType = "DICT_TYPE", targetId = "#id")
    public ApiResponse<Void> deleteType(@PathVariable Long id) {
        dictService.deleteType(id);
        return ApiResponse.ok();
    }

    @PostMapping("/data")
    @PreAuthorize("hasAuthority('system:dict:create')")
    @Audit(eventType = "DICT_DATA_CREATED", module = "数据字典", action = "新增字典数据",
            targetType = "DICT_DATA", targetId = "#result")
    public ApiResponse<Long> createData(@Valid @RequestBody DictDataRequest request) {
        return ApiResponse.ok(dictService.createData(request));
    }

    @PutMapping("/data/{id}")
    @PreAuthorize("hasAuthority('system:dict:update')")
    @Audit(eventType = "DICT_DATA_UPDATED", module = "数据字典", action = "修改字典数据",
            targetType = "DICT_DATA", targetId = "#id")
    public ApiResponse<Void> updateData(@PathVariable Long id, @Valid @RequestBody DictDataRequest request) {
        dictService.updateData(id, request);
        return ApiResponse.ok();
    }

    @DeleteMapping("/data/{id}")
    @PreAuthorize("hasAuthority('system:dict:delete')")
    @Audit(eventType = "DICT_DATA_DELETED", module = "数据字典", action = "删除字典数据",
            targetType = "DICT_DATA", targetId = "#id")
    public ApiResponse<Void> deleteData(@PathVariable Long id) {
        dictService.deleteData(id);
        return ApiResponse.ok();
    }

    /**
     * 按类型编码取启用项，供下拉框使用；登录用户均可读取。
     */
    @GetMapping("/data/by-type/{dictType}")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<DictDataView>> byType(@PathVariable String dictType) {
        return ApiResponse.ok(dictService.listByTypeCode(dictType));
    }
}
