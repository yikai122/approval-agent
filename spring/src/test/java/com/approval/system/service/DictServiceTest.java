package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.system.dto.DictDataRequest;
import com.approval.system.entity.SysDictType;
import com.approval.system.mapper.SysDictDataMapper;
import com.approval.system.mapper.SysDictTypeMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DictServiceTest {

    @Mock
    private SysDictTypeMapper typeMapper;
    @Mock
    private SysDictDataMapper dataMapper;
    @InjectMocks
    private DictService dictService;

    @Test
    void rejectsDuplicateValueInSameType() {
        SysDictType type = new SysDictType();
        type.setId(1L);
        when(typeMapper.selectById(1L)).thenReturn(type);
        when(dataMapper.selectCount(any())).thenReturn(1L);

        DictDataRequest request = new DictDataRequest(1L, "启用", "0", 0, 0, null);

        assertThatThrownBy(() -> dictService.createData(request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("字典值已存在");
    }

    @Test
    void rejectsUnknownTypeWhenCreatingData() {
        when(typeMapper.selectById(99L)).thenReturn(null);

        DictDataRequest request = new DictDataRequest(99L, "启用", "0", 0, 0, null);

        assertThatThrownBy(() -> dictService.createData(request))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("字典类型不存在");
    }
}
