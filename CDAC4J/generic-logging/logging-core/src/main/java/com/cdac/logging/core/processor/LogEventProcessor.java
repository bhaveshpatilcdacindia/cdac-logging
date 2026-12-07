package com.cdac.logging.core.processor;

import com.cdac.logging.LogEvent;

/**
 * Pre-dispatch processor hook for enriching, redacting, or transforming {@link LogEvent} instances.
 * Returning {@code null} suppresses the event.
 */
@FunctionalInterface
public interface LogEventProcessor {

    LogEvent process(LogEvent event);
}
