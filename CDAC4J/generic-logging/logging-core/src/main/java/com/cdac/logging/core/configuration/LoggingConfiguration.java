package com.cdac.logging.core.configuration;

import com.cdac.logging.LogLevel;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Configuration contract governing log thresholds, appender definitions, formatting patterns,
 * filters, processors, and correlation settings.
 */
public interface LoggingConfiguration {

    String KEY_LEVEL = "logging.level";
    String KEY_APPENDER = "logging.appender";
    String KEY_PATTERN = "logging.pattern";
    String KEY_FILE_PATH = "logging.file.path";
    String KEY_LOGGER_PREFIX = "logging.level.";
    String KEY_CORRELATION_KEY = "logging.correlationKey";

    LogLevel getRootLevel();

    /**
     * Resolves the effective {@link LogLevel} for a given logger name using longest-prefix
     * package/class matching before falling back to {@link #getRootLevel()}.
     */
    LogLevel getLevel(String loggerName);

    List<String> getAppenders();

    String getPattern();

    String getFilePath();

    String getProperty(String key, String defaultValue);

    Map<String, LogLevel> getLoggerLevels();

    Properties toProperties();

    default String getCorrelationKey() {
        return "correlationId";
    }

    default List<AppenderConfig> getAppenderConfigs() {
        return Collections.emptyList();
    }

    default List<FilterConfig> getFilterConfigs() {
        return Collections.emptyList();
    }

    default List<ProcessorConfig> getProcessorConfigs() {
        return Collections.emptyList();
    }
}
