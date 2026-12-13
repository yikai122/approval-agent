package com.approval.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AuditServiceJsonTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void oversizedExtraDegradesToValidJson() throws Exception {
        String huge = "{\"before\":\"" + "x".repeat(9000) + "\"}";
        String truncated = AuditService.truncateJson(huge, 8000);

        assertThat(truncated).contains("\"truncated\":true");
        assertThat(objectMapper.readTree(truncated).path("truncated").asBoolean()).isTrue();
        assertThat(truncated.length()).isLessThan(huge.length());
    }

    @Test
    void smallExtraIsKeptAsIs() {
        String small = "{\"before\":{},\"after\":{}}";
        assertThat(AuditService.truncateJson(small, 8000)).isEqualTo(small);
    }
}
