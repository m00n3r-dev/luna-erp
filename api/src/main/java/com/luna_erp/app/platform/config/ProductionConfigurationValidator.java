package com.luna_erp.app.platform.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

@Component
public class ProductionConfigurationValidator implements ApplicationRunner {

    private final Environment environment;

    public ProductionConfigurationValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        validate();
    }

    public void validate() {
        if (!Arrays.asList(environment.getActiveProfiles()).contains("prod")) {
            return;
        }

        String requiredVariables = environment.getProperty(
                "luna.production.required-environment-variables", "");
        List<String> missingVariables = Arrays.stream(requiredVariables.split(","))
                .map(String::trim)
                .filter(name -> !name.isBlank())
                .filter(name -> isBlank(environment.getProperty(name)))
                .toList();

        if (!missingVariables.isEmpty()) {
            throw new IllegalStateException(
                    "Missing required production configuration: " + String.join(", ", missingVariables));
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
