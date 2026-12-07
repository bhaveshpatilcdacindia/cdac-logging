package com.cdac.logging.core.configuration;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structured configuration entry for a {@code LogEventProcessor} plugin.
 */
public record ProcessorConfig(String type, Map<String, Object> options) {

    public ProcessorConfig {
        type = (type == null || type.isBlank()) ? "correlation" : type.trim().toLowerCase();
        options = options == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(options));
    }

    public String getString(String key, String defaultValue) {
        Object val = options.get(key);
        return val == null ? defaultValue : String.valueOf(val);
    }

    public List<String> getStringList(String key) {
        Object val = options.get(key);
        if (val instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return Collections.emptyList();
    }
}
