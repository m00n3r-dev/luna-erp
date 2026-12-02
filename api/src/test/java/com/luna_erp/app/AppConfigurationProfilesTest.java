package com.luna_erp.app;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class AppConfigurationProfilesTest {

    @Value("${luna.environment}")
    private String environment;

    @Value("${server.port}")
    private int serverPort;

    @Test
    void loadsTheTestProfileWithSafeTestSettings() {
        assertThat(environment).isEqualTo("test");
        assertThat(serverPort).isZero();
    }
}
