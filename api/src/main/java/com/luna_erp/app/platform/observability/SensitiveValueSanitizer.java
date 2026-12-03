package com.luna_erp.app.platform.observability;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class SensitiveValueSanitizer {

    private static final Pattern AUTHORIZATION_PATTERN = Pattern.compile(
            "(?i)(authorization\\s*[:=]\\s*bearer\\s+)[^,\\s]+|"
                    + "(password|secret|token|api[-_]?key|private[-_]?key)\\s*[:=]\\s*[^,\\s]+"
    );
    private static final String REDACTED = "[REDACTED]";

    private SensitiveValueSanitizer() {
    }

    public static String sanitize(String value) {
        if (value == null) {
            return null;
        }
        return AUTHORIZATION_PATTERN.matcher(value).replaceAll(match -> {
            String matched = match.group();
            int separator = matched.indexOf('=');
            if (separator < 0) {
                separator = matched.indexOf(':');
            }
            if (separator < 0) {
                return REDACTED;
            }
            String prefix = matched.substring(0, separator + 1);
            if (prefix.endsWith(":")) {
                prefix += " ";
            }
            return prefix + REDACTED;
        });
    }

    public static Map<String, ?> sanitize(Map<String, ?> values) {
        return values.entrySet().stream()
                .collect(java.util.stream.Collectors.toUnmodifiableMap(
                        Map.Entry::getKey,
                        entry -> isSensitiveKey(entry.getKey()) ? REDACTED : entry.getValue()));
    }

    private static boolean isSensitiveKey(String key) {
        String normalized = key.toLowerCase(Locale.ROOT);
        return normalized.contains("password")
                || normalized.contains("secret")
                || normalized.contains("token")
                || normalized.contains("api_key")
                || normalized.contains("apikey")
                || normalized.contains("private_key")
                || normalized.contains("privatekey");
    }
}
