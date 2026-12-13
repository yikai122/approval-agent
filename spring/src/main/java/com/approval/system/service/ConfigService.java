package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.common.PageResult;
import com.approval.system.dto.ConfigRequest;
import com.approval.system.dto.ConfigView;
import com.approval.system.entity.SysConfig;
import com.approval.system.mapper.SysConfigMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class ConfigService {

    private final SysConfigMapper configMapper;

    public PageResult<ConfigView> page(long pageNo, long pageSize, String keyword) {
        LambdaQueryWrapper<SysConfig> wrapper = Wrappers.lambdaQuery(SysConfig.class);
        if (StringUtils.hasText(keyword)) {
            wrapper.and(q -> q.like(SysConfig::getConfigKey, keyword)
                    .or().like(SysConfig::getName, keyword));
        }
        wrapper.orderByAsc(SysConfig::getConfigKey);
        IPage<SysConfig> result = configMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        return new PageResult<>(result.getRecords().stream().map(this::toView).toList(),
                result.getTotal(), result.getCurrent(), result.getSize());
    }

    public ConfigView getByKey(String configKey) {
        SysConfig config = configMapper.selectOne(Wrappers.lambdaQuery(SysConfig.class)
                .eq(SysConfig::getConfigKey, configKey)
                .eq(SysConfig::getStatus, 0));
        if (config == null) {
            throw BusinessException.notFound("参数不存在或已停用");
        }
        return toView(config);
    }

    @Transactional
    public Long create(ConfigRequest request) {
        ensureKeyAvailable(request.configKey(), null);
        SysConfig config = new SysConfig();
        apply(config, request);
        configMapper.insert(config);
        return config.getId();
    }

    @Transactional
    public void update(Long id, ConfigRequest request) {
        SysConfig config = require(id);
        ensureKeyAvailable(request.configKey(), id);
        apply(config, request);
        configMapper.updateById(config);
    }

    @Transactional
    public void delete(Long id) {
        require(id);
        configMapper.deleteById(id);
    }

    private SysConfig require(Long id) {
        SysConfig config = configMapper.selectById(id);
        if (config == null) {
            throw BusinessException.notFound("参数不存在");
        }
        return config;
    }

    private void apply(SysConfig config, ConfigRequest request) {
        config.setConfigKey(request.configKey());
        config.setConfigValue(request.configValue());
        config.setName(request.name());
        config.setStatus(request.status() == null ? 0 : normalizeStatus(request.status()));
        config.setDescription(request.description());
    }

    private void ensureKeyAvailable(String configKey, Long excludeId) {
        LambdaQueryWrapper<SysConfig> wrapper = Wrappers.lambdaQuery(SysConfig.class)
                .eq(SysConfig::getConfigKey, configKey);
        if (excludeId != null) {
            wrapper.ne(SysConfig::getId, excludeId);
        }
        if (configMapper.selectCount(wrapper) > 0) {
            throw BusinessException.conflict("参数键已存在");
        }
    }

    private int normalizeStatus(Integer status) {
        if (status != 0 && status != 1) {
            throw new BusinessException("状态取值只能是 0 或 1");
        }
        return status;
    }

    private ConfigView toView(SysConfig config) {
        return new ConfigView(config.getId(), config.getConfigKey(), config.getConfigValue(),
                config.getName(), config.getStatus(), config.getDescription(), config.getUpdatedTime());
    }
}
