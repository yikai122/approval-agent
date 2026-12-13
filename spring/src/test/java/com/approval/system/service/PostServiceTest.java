package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.system.entity.SysPost;
import com.approval.system.mapper.SysPostMapper;
import com.approval.system.mapper.SysUserPostMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PostServiceTest {

    @Mock
    private SysPostMapper postMapper;
    @Mock
    private SysUserPostMapper userPostMapper;
    @InjectMocks
    private PostService postService;

    @Test
    void refusesDeleteWhenUsersAssigned() {
        SysPost post = new SysPost();
        post.setId(1L);
        when(postMapper.selectById(1L)).thenReturn(post);
        when(userPostMapper.countByPostId(anyLong())).thenReturn(2L);

        assertThatThrownBy(() -> postService.delete(1L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("仍有用户");
    }
}
