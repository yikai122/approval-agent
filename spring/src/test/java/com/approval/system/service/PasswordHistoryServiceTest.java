package com.approval.system.service;

import com.approval.common.BusinessException;
import com.approval.system.mapper.SysPasswordHistoryMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordHistoryServiceTest {

    @Mock
    private SysPasswordHistoryMapper historyMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @InjectMocks
    private PasswordHistoryService passwordHistoryService;

    @Test
    void rejectsPasswordUsedInRecentHistory() {
        when(historyMapper.findRecentHashes(1L, 5)).thenReturn(List.of("$2a$12$old"));
        when(passwordEncoder.matches("Reuse@123456", "$2a$12$old")).thenReturn(true);

        assertThatThrownBy(() -> passwordHistoryService.ensureNotReused(1L, "Reuse@123456"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("最近 5 次");
    }
}
