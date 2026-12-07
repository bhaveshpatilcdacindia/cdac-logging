package com.cdac.logging.core.filter;

import com.cdac.logging.LogEvent;
import com.cdac.logging.LogLevel;
import com.cdac.logging.Marker;
import com.cdac.logging.core.configuration.LoggingConfiguration;

import java.util.Objects;

/**
 * Threshold filter comparing each event's {@link LogLevel} against the configured level
 * for the target logger.
 */
public final class LevelFilter implements LogFilter {

    private volatile LoggingConfiguration configuration;

    public LevelFilter(LoggingConfiguration configuration) {
        this.configuration = Objects.requireNonNull(configuration, "configuration must not be null");
    }

    public void updateConfiguration(LoggingConfiguration configuration) {
        this.configuration = Objects.requireNonNull(configuration, "configuration must not be null");
    }

    @Override
    public boolean isEnabled(String loggerName, LogLevel level, Marker marker) {
        if (level == null) {
            return false;
        }
        LogLevel threshold = configuration.getLevel(loggerName);
        return level.isEnabledFor(threshold);
    }

    @Override
    public boolean accept(LogEvent event) {
        if (event == null) {
            return false;
        }
        return isEnabled(event.getLoggerName(), event.getLevel(), event.getMarker());
    }
}
