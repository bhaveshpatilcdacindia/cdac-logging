package com.cdac.logging.core.configuration;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Structured configuration entry for a filter plugin.
 */
public record FilterConfig(String type, Map<String, Object> options) {

    public FilterConfig {
        type = (type == null || type.isBlank()) ? "level" : type.trim().toLowerCase();
        options = options == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(options));
    }

    public String getString(String key, String defaultValue) {
        Object val = options.get(key);
        return val == null ? defaultValue : String.valueOf(val);
    }
}
