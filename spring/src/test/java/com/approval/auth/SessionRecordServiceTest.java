package com.approval.auth;

import com.approval.auth.entity.SysUserSession;
import com.approval.auth.mapper.SysUserSessionMapper;
import com.approval.config.SecurityProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SessionRecordServiceTest {

    @Mock
    private SysUserSessionMapper sessionMapper;

    @Test
    void openStoresHashedSessionIdAndExpiry() {
        SecurityProperties properties = new SecurityProperties(null,
                new SecurityProperties.Session(Duration.ofHours(8)), null);
        SessionRecordService service = new SessionRecordService(sessionMapper, properties);
        SessionMeta meta = new SessionMeta("public-id", "raw-session-id", 7L, "alice",
                "10.0.0.8", "Mozilla/5.0", System.currentTimeMillis());

        service.open(meta);

        ArgumentCaptor<SysUserSession> captor = ArgumentCaptor.forClass(SysUserSession.class);
        verify(sessionMapper).insert(captor.capture());
        SysUserSession saved = captor.getValue();
        assertThat(saved.getUuid()).isEqualTo("public-id");
        assertThat(saved.getSessionIdHash()).isNotEqualTo("raw-session-id").hasSize(64);
        assertThat(saved.getUserId()).isEqualTo(7L);
        assertThat(saved.getExpiresTime()).isAfter(saved.getLoginTime());
    }
}
