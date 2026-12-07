package com.cdac.logging.core.configuration;

import com.cdac.logging.LogLevel;

/**
 * Structured configuration for an individual appender definition.
 */
public record AppenderConfig(
        String name,
        String type,
        boolean enabled,
        LogLevel level,
        String layout,
        String pattern,
        String filePath,
        boolean append,
        RollingPolicyConfig rollingPolicy
) {
    public AppenderConfig {
        name = (name == null || name.isBlank()) ? "default" : name.trim();
        type = (type == null || type.isBlank()) ? "console" : type.trim().toLowerCase();
        layout = (layout == null || layout.isBlank()) ? "pattern" : layout.trim().toLowerCase();
        rollingPolicy = rollingPolicy != null ? rollingPolicy : RollingPolicyConfig.defaults();
    }
}
