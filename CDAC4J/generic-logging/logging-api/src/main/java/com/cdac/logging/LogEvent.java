package com.cdac.logging;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;

/**
 * Immutable contract representing a single captured log event passed from the API/core
 * layer to backend handlers and appenders.
 */
public interface LogEvent {

    Instant getTimestamp();

    LogLevel getLevel();

    String getLoggerName();

    String getThreadName();

    String getMessage();

    Object[] getArguments();

    Throwable getThrowable();

    Marker getMarker();

    Map<String, String> getMdcContext();

    /**
     * Structured key-value attributes attached to this event.
     */
    default Map<String, Object> getFields() {
        return Collections.emptyMap();
    }

    /**
     * Resolved correlation identifier for cross-service/cross-language tracing, or {@code null}.
     */
    default String getCorrelationId() {
        return null;
    }
}
