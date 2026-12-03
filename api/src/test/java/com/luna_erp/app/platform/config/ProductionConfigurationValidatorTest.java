package com.luna_erp.app.platform.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionConfigurationValidatorTest {

    @Test
    void ignoresRequiredProductionSettingsOutsideProduction() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("luna.production.required-environment-variables", "OAUTH2_ISSUER_URI")
                .withProperty("spring.profiles.active", "test");

        assertThatCode(() -> new ProductionConfigurationValidator(environment).validate())
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsMissingRequiredProductionSettings() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("luna.production.required-environment-variables", "OAUTH2_ISSUER_URI,OAUTH2_AUDIENCE")
                .withProperty("spring.profiles.active", "prod");

        assertThatThrownBy(() -> new ProductionConfigurationValidator(environment).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OAUTH2_ISSUER_URI")
                .hasMessageContaining("OAUTH2_AUDIENCE");
    }

    @Test
    void acceptsConfiguredRequiredProductionSettings() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("luna.production.required-environment-variables", "OAUTH2_ISSUER_URI,OAUTH2_AUDIENCE")
                .withProperty("OAUTH2_ISSUER_URI", "https://issuer.example")
                .withProperty("OAUTH2_AUDIENCE", "luna-erp")
                .withProperty("spring.profiles.active", "prod");

        assertThatCode(() -> new ProductionConfigurationValidator(environment).validate())
                .doesNotThrowAnyException();
    }
}
