package com.cdac.logging.core.configuration;

import com.cdac.logging.LogLevel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * Immutable default {@link LoggingConfiguration} with programmatic builder
 * support
 * and full compatibility with both flat properties and structured YAML schemas.
 */
public final class DefaultConfiguration implements LoggingConfiguration {

    public static final LogLevel DEFAULT_LEVEL = LogLevel.INFO;
    public static final String DEFAULT_APPENDER = "CONSOLE";
    public static final String DEFAULT_PATTERN = "%d{yyyy-MM-dd HH:mm:ss} [%level] [%thread] %logger - %msg%n";
    public static final String DEFAULT_FILE_PATH = "logs/application.log";
    public static final String DEFAULT_CORRELATION_KEY = "correlationId";

    private final LogLevel rootLevel;
    private final List<String> appenders;
    private final String pattern;
    private final String filePath;
    private final String correlationKey;
    private final Map<String, LogLevel> loggerLevels;
    private final List<AppenderConfig> appenderConfigs;
    private final List<FilterConfig> filterConfigs;
    private final List<ProcessorConfig> processorConfigs;
    private final Properties rawProperties;

    private DefaultConfiguration(Builder builder) {
        this.rootLevel = builder.rootLevel;
        this.pattern = builder.pattern;
        this.filePath = builder.filePath;
        this.correlationKey = builder.correlationKey;
        this.loggerLevels = Collections.unmodifiableMap(new LinkedHashMap<>(builder.loggerLevels));
        this.filterConfigs = List.copyOf(builder.filterConfigs);
        this.processorConfigs = List.copyOf(builder.processorConfigs);

        if (!builder.appenderConfigs.isEmpty()) {
            this.appenderConfigs = List.copyOf(builder.appenderConfigs);
            this.appenders = this.appenderConfigs.stream()
                    .filter(AppenderConfig::enabled)
                    .map(AppenderConfig::type)
                    .toList();
        } else {
            this.appenders = List.copyOf(builder.appenders);
            this.appenderConfigs = synthesizeAppenderConfigs(this.appenders, this.rootLevel, this.pattern,
                    this.filePath);
        }

        this.rawProperties = new Properties();
        this.rawProperties.putAll(builder.rawProperties);
        this.rawProperties.setProperty(KEY_LEVEL, rootLevel.name());
        this.rawProperties.setProperty(KEY_APPENDER, String.join(",", this.appenders));
        this.rawProperties.setProperty(KEY_PATTERN, pattern);
        this.rawProperties.setProperty(KEY_FILE_PATH, filePath);
        this.rawProperties.setProperty(KEY_CORRELATION_KEY, correlationKey);
    }

    private static List<AppenderConfig> synthesizeAppenderConfigs(List<String> appenders,
            LogLevel rootLevel,
            String pattern,
            String filePath) {
        List<AppenderConfig> configs = new ArrayList<>();
        for (String name : appenders) {
            String normalized = name.trim().toLowerCase();
            configs.add(new AppenderConfig(
                    normalized,
                    normalized,
                    true,
                    null,
                    "pattern",
                    pattern,
                    filePath,
                    true,
                    RollingPolicyConfig.defaults()));
        }
        return List.copyOf(configs);
    }

    public static DefaultConfiguration defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    public LogLevel getRootLevel() {
        return rootLevel;
    }

    @Override
    public LogLevel getLevel(String loggerName) {
        if (loggerName == null || loggerName.isBlank() || loggerLevels.isEmpty()) {
            return rootLevel;
        }
        LogLevel exact = loggerLevels.get(loggerName);
        if (exact != null) {
            return exact;
        }
        String candidate = loggerName;
        int dotIndex;
        while ((dotIndex = candidate.lastIndexOf('.')) > 0) {
            candidate = candidate.substring(0, dotIndex);
            LogLevel matched = loggerLevels.get(candidate);
            if (matched != null) {
                return matched;
            }
        }
        return rootLevel;
    }

    @Override
    public List<String> getAppenders() {
        return appenders;
    }

    @Override
    public String getPattern() {
        return pattern;
    }

    @Override
    public String getFilePath() {
        return filePath;
    }

    @Override
    public String getCorrelationKey() {
        return correlationKey;
    }

    @Override
    public List<AppenderConfig> getAppenderConfigs() {
        return appenderConfigs;
    }

    @Override
    public List<FilterConfig> getFilterConfigs() {
        return filterConfigs;
    }

    @Override
    public List<ProcessorConfig> getProcessorConfigs() {
        return processorConfigs;
    }

    @Override
    public String getProperty(String key, String defaultValue) {
        return rawProperties.getProperty(key, defaultValue);
    }

    @Override
    public Map<String, LogLevel> getLoggerLevels() {
        return loggerLevels;
    }

    @Override
    public Properties toProperties() {
        Properties copy = new Properties();
        copy.putAll(rawProperties);
        return copy;
    }

    public static final class Builder {
        private LogLevel rootLevel = DEFAULT_LEVEL;
        private List<String> appenders = new ArrayList<>(List.of(DEFAULT_APPENDER));
        private String pattern = DEFAULT_PATTERN;
        private String filePath = DEFAULT_FILE_PATH;
        private String correlationKey = DEFAULT_CORRELATION_KEY;
        private final Map<String, LogLevel> loggerLevels = new LinkedHashMap<>();
        private final List<AppenderConfig> appenderConfigs = new ArrayList<>();
        private final List<FilterConfig> filterConfigs = new ArrayList<>();
        private final List<ProcessorConfig> processorConfigs = new ArrayList<>();
        private final Properties rawProperties = new Properties();

        public Builder rootLevel(LogLevel rootLevel) {
            this.rootLevel = Objects.requireNonNull(rootLevel, "rootLevel must not be null");
            return this;
        }

        public Builder appenders(List<String> appenders) {
            Objects.requireNonNull(appenders, "appenders must not be null");
            List<String> cleaned = appenders.stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
            this.appenders = cleaned.isEmpty() ? List.of(DEFAULT_APPENDER) : new ArrayList<>(cleaned);
            return this;
        }

        public Builder appender(String appender) {
            if (appender == null || appender.isBlank()) {
                return this;
            }
            return appenders(List.of(appender.split(",")));
        }

        public Builder pattern(String pattern) {
            if (pattern != null && !pattern.isBlank()) {
                this.pattern = pattern;
            }
            return this;
        }

        public Builder filePath(String filePath) {
            if (filePath != null && !filePath.isBlank()) {
                this.filePath = filePath;
            }
            return this;
        }

        public Builder correlationKey(String correlationKey) {
            if (correlationKey != null && !correlationKey.isBlank()) {
                this.correlationKey = correlationKey.trim();
            }
            return this;
        }

        public Builder loggerLevel(String loggerName, LogLevel level) {
            if (loggerName != null && !loggerName.isBlank() && level != null) {
                this.loggerLevels.put(loggerName.trim(), level);
            }
            return this;
        }

        public Builder addAppenderConfig(AppenderConfig config) {
            if (config != null) {
                this.appenderConfigs.add(config);
            }
            return this;
        }

        public Builder addFilterConfig(FilterConfig config) {
            if (config != null) {
                this.filterConfigs.add(config);
            }
            return this;
        }

        public Builder addProcessorConfig(ProcessorConfig config) {
            if (config != null) {
                this.processorConfigs.add(config);
            }
            return this;
        }

        public Builder properties(Properties properties) {
            if (properties != null) {
                this.rawProperties.putAll(properties);
            }
            return this;
        }

        public DefaultConfiguration build() {
            return new DefaultConfiguration(this);
        }
    }
}
