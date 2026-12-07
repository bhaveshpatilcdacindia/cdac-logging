package com.cdac.logging.core.event;

import com.cdac.logging.LogEvent;

/**
 * Extension point implemented by backend modules to consume dispatched {@link LogEvent} instances
 * without introducing compile-time dependencies from {@code logging-core} to {@code logging-backend}.
 */
public interface LogEventHandler {

    void handle(LogEvent event);

    default void close() {
    }
}
