package com.cdac.logging.backend.layout;

import com.cdac.logging.LogEvent;

/**
 * Converts a {@link LogEvent} into a formatted string representation suitable for an appender.
 */
public interface Layout {

    String format(LogEvent event);

    default String getContentType() {
        return "text/plain";
    }
}
