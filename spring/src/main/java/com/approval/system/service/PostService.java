package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.common.PageResult;
import com.approval.system.dto.PostRequest;
import com.approval.system.dto.PostView;
import com.approval.system.entity.SysPost;
import com.approval.system.mapper.SysPostMapper;
import com.approval.system.mapper.SysUserPostMapper;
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
public class PostService {

    private final SysPostMapper postMapper;
    private final SysUserPostMapper userPostMapper;

    public PageResult<PostView> page(long pageNo, long pageSize, String keyword) {
        LambdaQueryWrapper<SysPost> wrapper = Wrappers.lambdaQuery(SysPost.class);
        if (StringUtils.hasText(keyword)) {
            wrapper.and(q -> q.like(SysPost::getCode, keyword).or().like(SysPost::getName, keyword));
        }
        wrapper.orderByAsc(SysPost::getSort).orderByAsc(SysPost::getId);
        IPage<SysPost> result = postMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        return new PageResult<>(result.getRecords().stream().map(this::toView).toList(),
                result.getTotal(), result.getCurrent(), result.getSize());
    }

    public List<PostView> listAll() {
        return postMapper.selectList(Wrappers.lambdaQuery(SysPost.class)
                        .orderByAsc(SysPost::getSort).orderByAsc(SysPost::getId))
                .stream().map(this::toView).toList();
    }

    @Transactional
    public Long create(PostRequest request) {
        ensureCodeAvailable(request.code(), null);
        SysPost post = new SysPost();
        apply(post, request);
        postMapper.insert(post);
        return post.getId();
    }

    @Transactional
    public void update(Long id, PostRequest request) {
        SysPost post = require(id);
        ensureCodeAvailable(request.code(), id);
        apply(post, request);
        postMapper.updateById(post);
    }

    @Transactional
    public void delete(Long id) {
        require(id);
        if (userPostMapper.countByPostId(id) > 0) {
            throw BusinessException.conflict("该岗位下仍有用户，无法删除");
        }
        postMapper.deleteById(id);
    }

    private SysPost require(Long id) {
        SysPost post = postMapper.selectById(id);
        if (post == null) {
            throw BusinessException.notFound("岗位不存在");
        }
        return post;
    }

    private void apply(SysPost post, PostRequest request) {
        post.setCode(request.code());
        post.setName(request.name());
        post.setSort(request.sort() == null ? 0 : request.sort());
        post.setStatus(request.status() == null ? 0 : normalizeStatus(request.status()));
        post.setDescription(request.description());
    }

    private void ensureCodeAvailable(String code, Long excludeId) {
        LambdaQueryWrapper<SysPost> wrapper = Wrappers.lambdaQuery(SysPost.class).eq(SysPost::getCode, code);
        if (excludeId != null) {
            wrapper.ne(SysPost::getId, excludeId);
        }
        if (postMapper.selectCount(wrapper) > 0) {
            throw BusinessException.conflict("岗位编码已存在");
        }
    }

    private int normalizeStatus(Integer status) {
        if (status != 0 && status != 1) {
            throw new BusinessException("状态取值只能是 0 或 1");
        }
        return status;
    }

    private PostView toView(SysPost post) {
        return new PostView(post.getId(), post.getCode(), post.getName(), post.getSort(),
                post.getStatus(), post.getDescription(), post.getCreatedTime());
    }
}
