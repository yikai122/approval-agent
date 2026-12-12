package com.approval.auth;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;

class TotpServiceTest {

    private final TotpService totpService = new TotpService();

    @Test
    void matchesRfc6238ReferenceVector() {
        byte[] key = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        // RFC 6238 附录 B：T=59 时 8 位结果为 94287082，本项目取 6 位即 287082
        assertThat(totpService.generateCode(key, 59 / 30)).isEqualTo("287082");
    }

    @Test
    void base32RoundTrip() {
        byte[] raw = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        String encoded = TotpService.base32Encode(raw);
        assertThat(TotpService.base32Decode(encoded)).isEqualTo(raw);
        assertThat(encoded).doesNotContain("=");
    }

    @Test
    void verifyAcceptsCurrentWindowAndRejectsReplay() {
        String secret = totpService.generateSecret();
        long window = Instant.now().getEpochSecond() / 30;
        String code = totpService.generateCode(TotpService.base32Decode(secret), window);

        OptionalLong first = totpService.verify(secret, code, null);
        assertThat(first).isPresent();
        assertThat(first.getAsLong()).isEqualTo(window);

        // 同一时间步不能被重复使用
        assertThat(totpService.verify(secret, code, window)).isEmpty();
    }

    @Test
    void verifyRejectsMalformedInput() {
        assertThat(totpService.verify(null, "123456", null)).isEmpty();
        assertThat(totpService.verify("INVALID", "123456", null)).isEmpty();
        assertThat(totpService.verify(totpService.generateSecret(), "abcdef", null)).isEmpty();
        assertThat(totpService.verify(totpService.generateSecret(), "123456", null)).isEmpty();
    }
}
