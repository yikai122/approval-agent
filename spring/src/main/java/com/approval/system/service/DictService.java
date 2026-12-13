package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.common.PageResult;
import com.approval.system.dto.DictDataRequest;
import com.approval.system.dto.DictDataView;
import com.approval.system.dto.DictTypeRequest;
import com.approval.system.dto.DictTypeView;
import com.approval.system.entity.SysDictData;
import com.approval.system.entity.SysDictType;
import com.approval.system.mapper.SysDictDataMapper;
import com.approval.system.mapper.SysDictTypeMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DictService {

    private final SysDictTypeMapper typeMapper;
    private final SysDictDataMapper dataMapper;

    public PageResult<DictTypeView> pageTypes(long pageNo, long pageSize, String keyword) {
        LambdaQueryWrapper<SysDictType> wrapper = Wrappers.lambdaQuery(SysDictType.class);
        if (StringUtils.hasText(keyword)) {
            wrapper.and(q -> q.like(SysDictType::getDictType, keyword)
                    .or().like(SysDictType::getName, keyword));
        }
        wrapper.orderByAsc(SysDictType::getId);
        IPage<SysDictType> result = typeMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        List<DictTypeView> records = result.getRecords().stream().map(this::toView).toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    public List<DictTypeView> listTypes() {
        return typeMapper.selectList(Wrappers.lambdaQuery(SysDictType.class).orderByAsc(SysDictType::getId))
                .stream().map(this::toView).toList();
    }

    public List<DictDataView> listData(Long typeId) {
        requireType(typeId);
        return dataMapper.selectList(Wrappers.lambdaQuery(SysDictData.class)
                        .eq(SysDictData::getTypeId, typeId)
                        .orderByAsc(SysDictData::getSort)
                        .orderByAsc(SysDictData::getId))
                .stream().map(this::toView).toList();
    }

    /**
     * 按字典类型编码取启用项，供前端下拉使用。
     */
    public List<DictDataView> listByTypeCode(String dictType) {
        SysDictType type = typeMapper.selectOne(Wrappers.lambdaQuery(SysDictType.class)
                .eq(SysDictType::getDictType, dictType)
                .eq(SysDictType::getStatus, 0));
        if (type == null) {
            throw BusinessException.notFound("字典类型不存在或已停用");
        }
        return dataMapper.selectList(Wrappers.lambdaQuery(SysDictData.class)
                        .eq(SysDictData::getTypeId, type.getId())
                        .eq(SysDictData::getStatus, 0)
                        .orderByAsc(SysDictData::getSort)
                        .orderByAsc(SysDictData::getId))
                .stream().map(this::toView).toList();
    }

    @Transactional
    public Long createType(DictTypeRequest request) {
        ensureTypeCodeAvailable(request.dictType(), null);
        SysDictType type = new SysDictType();
        applyType(type, request);
        typeMapper.insert(type);
        return type.getId();
    }

    @Transactional
    public void updateType(Long id, DictTypeRequest request) {
        SysDictType type = requireType(id);
        ensureTypeCodeAvailable(request.dictType(), id);
        applyType(type, request);
        typeMapper.updateById(type);
    }

    @Transactional
    public void deleteType(Long id) {
        requireType(id);
        dataMapper.delete(Wrappers.lambdaQuery(SysDictData.class).eq(SysDictData::getTypeId, id));
        typeMapper.deleteById(id);
    }

    @Transactional
    public Long createData(DictDataRequest request) {
        requireType(request.typeId());
        ensureValueAvailable(request.typeId(), request.value(), null);
        SysDictData data = new SysDictData();
        applyData(data, request);
        dataMapper.insert(data);
        return data.getId();
    }

    @Transactional
    public void updateData(Long id, DictDataRequest request) {
        SysDictData data = dataMapper.selectById(id);
        if (data == null) {
            throw BusinessException.notFound("字典数据不存在");
        }
        requireType(request.typeId());
        ensureValueAvailable(request.typeId(), request.value(), id);
        applyData(data, request);
        dataMapper.updateById(data);
    }

    @Transactional
    public void deleteData(Long id) {
        if (dataMapper.selectById(id) == null) {
            throw BusinessException.notFound("字典数据不存在");
        }
        dataMapper.deleteById(id);
    }

    private void applyType(SysDictType type, DictTypeRequest request) {
        type.setDictType(request.dictType());
        type.setName(request.name());
        type.setStatus(request.status() == null ? 0 : normalizeStatus(request.status()));
        type.setDescription(request.description());
    }

    private void applyData(SysDictData data, DictDataRequest request) {
        data.setTypeId(request.typeId());
        data.setLabel(request.label());
        data.setDictValue(request.value());
        data.setSort(request.sort() == null ? 0 : request.sort());
        data.setStatus(request.status() == null ? 0 : normalizeStatus(request.status()));
        data.setDescription(request.description());
    }

    private void ensureTypeCodeAvailable(String dictType, Long excludeId) {
        LambdaQueryWrapper<SysDictType> wrapper = Wrappers.lambdaQuery(SysDictType.class)
                .eq(SysDictType::getDictType, dictType);
        if (excludeId != null) {
            wrapper.ne(SysDictType::getId, excludeId);
        }
        if (typeMapper.selectCount(wrapper) > 0) {
            throw BusinessException.conflict("字典类型已存在");
        }
    }

    private void ensureValueAvailable(Long typeId, String value, Long excludeId) {
        LambdaQueryWrapper<SysDictData> wrapper = Wrappers.lambdaQuery(SysDictData.class)
                .eq(SysDictData::getTypeId, typeId)
                .eq(SysDictData::getDictValue, value);
        if (excludeId != null) {
            wrapper.ne(SysDictData::getId, excludeId);
        }
        if (dataMapper.selectCount(wrapper) > 0) {
            throw BusinessException.conflict("同一字典类型下字典值已存在");
        }
    }

    private SysDictType requireType(Long typeId) {
        SysDictType type = typeId == null ? null : typeMapper.selectById(typeId);
        if (type == null) {
            throw BusinessException.notFound("字典类型不存在");
        }
        return type;
    }

    private int normalizeStatus(Integer status) {
        if (status != 0 && status != 1) {
            throw new BusinessException("状态取值只能是 0 或 1");
        }
        return status;
    }

    private DictTypeView toView(SysDictType type) {
        return new DictTypeView(type.getId(), type.getDictType(), type.getName(), type.getStatus(),
                type.getDescription(), type.getCreatedTime());
    }

    private DictDataView toView(SysDictData data) {
        return new DictDataView(data.getId(), data.getTypeId(), data.getLabel(), data.getDictValue(),
                data.getSort(), data.getStatus(), data.getDescription());
    }
}
