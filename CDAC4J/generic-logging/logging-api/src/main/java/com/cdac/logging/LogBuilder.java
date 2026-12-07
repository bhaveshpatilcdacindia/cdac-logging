package com.cdac.logging;

import java.util.Map;

/**
 * Fluent builder for emitting structured log events with optional {@link Marker},
 * key-value fields, and exception cause.
 */
public interface LogBuilder {

    LogBuilder marker(Marker marker);

    LogBuilder field(String key, Object value);

    LogBuilder fields(Map<String, ?> fields);

    LogBuilder cause(Throwable throwable);

    void log(String message);

    void log(String message, Object... args);
}
