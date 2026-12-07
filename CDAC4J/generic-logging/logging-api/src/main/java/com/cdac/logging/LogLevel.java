package com.cdac.logging;

import java.util.Locale;

/**
 * Standard severity levels for log events, ordered from finest verbosity to highest severity.
 */
public enum LogLevel {
    TRACE(100),
    DEBUG(200),
    INFO(300),
    WARN(400),
    ERROR(500),
    OFF(Integer.MAX_VALUE);

    private final int severity;

    LogLevel(int severity) {
        this.severity = severity;
    }

    /**
     * Returns the numeric severity used for threshold comparisons.
     */
    public int getSeverity() {
        return severity;
    }

    /**
     * Returns {@code true} if an event at this level should be logged when the active threshold is {@code threshold}.
     */
    public boolean isEnabledFor(LogLevel threshold) {
        if (threshold == null || threshold == OFF || this == OFF) {
            return false;
        }
        return this.severity >= threshold.severity;
    }

    /**
     * Parses a level name case-insensitively, returning {@code fallback} when blank or unknown.
     */
    public static LogLevel parse(String value, LogLevel fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return LogLevel.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }
}
