package com.cdac.logging.core.configuration;

/**
 * Rolling-file policy configuration matching {@code spec/config-schema.json}.
 */
public record RollingPolicyConfig(
        String maxFileSize,
        int maxHistory,
        String fileNamePattern,
        boolean rollOnDate
) {
    public static final String DEFAULT_MAX_FILE_SIZE = "10MB";
    public static final int DEFAULT_MAX_HISTORY = 5;

    public RollingPolicyConfig {
        maxFileSize = (maxFileSize == null || maxFileSize.isBlank()) ? DEFAULT_MAX_FILE_SIZE : maxFileSize.trim();
        maxHistory = maxHistory <= 0 ? DEFAULT_MAX_HISTORY : maxHistory;
        fileNamePattern = (fileNamePattern == null || fileNamePattern.isBlank()) ? null : fileNamePattern.trim();
    }

    public static RollingPolicyConfig defaults() {
        return new RollingPolicyConfig(DEFAULT_MAX_FILE_SIZE, DEFAULT_MAX_HISTORY, null, false);
    }
}
