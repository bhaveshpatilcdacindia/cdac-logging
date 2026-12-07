package com.cdac.logging.core.filter;

import com.cdac.logging.LogEvent;
import com.cdac.logging.LogLevel;
import com.cdac.logging.Marker;

/**
 * Filter contract evaluated before constructing or dispatching log events.
 */
public interface LogFilter {

    /**
     * Fast pre-check used by {@code is*Enabled()} methods before building a {@link LogEvent}.
     */
    default boolean isEnabled(String loggerName, LogLevel level, Marker marker) {
        return true;
    }

    /**
     * Evaluates a constructed {@link LogEvent}. Returning {@code false} drops the event.
     */
    boolean accept(LogEvent event);
}
