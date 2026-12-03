package com.luna_erp.app.platform.observability;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SensitiveValueSanitizerTest {

    @Test
    void redactsSensitiveTextValues() {
        String value = "authorization: Bearer abc123 password=secret-value tenant=tenant-1";

        assertThat(SensitiveValueSanitizer.sanitize(value))
                .isEqualTo("authorization: [REDACTED] password=[REDACTED] tenant=tenant-1");
    }

    @Test
    void redactsSensitiveMapKeys() {
        Map<String, ?> sanitized = SensitiveValueSanitizer.sanitize(Map.of(
                "username", "alice",
                "accessToken", "secret-token",
                "password", "secret-password"));

        assertThat(sanitized.get("username")).isEqualTo("alice");
        assertThat(sanitized.get("accessToken")).isEqualTo("[REDACTED]");
        assertThat(sanitized.get("password")).isEqualTo("[REDACTED]");
    }
}
