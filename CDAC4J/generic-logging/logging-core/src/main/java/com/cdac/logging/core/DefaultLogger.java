package com.cdac.logging.core;

import com.cdac.logging.LogLevel;
import com.cdac.logging.Logger;
import com.cdac.logging.Marker;
import com.cdac.logging.core.event.DefaultLogEvent;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;

/**
 * Core {@link Logger} implementation that checks level filters before building
 * a {@link DefaultLogEvent}
 * and dispatching it through the owning {@link LoggerContext}.
 */
public final class DefaultLogger implements Logger {

    private final String name;
    private final LoggerContext context;

    public DefaultLogger(String name, LoggerContext context) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Logger name must not be null or blank");
        }
        this.name = name;
        this.context = Objects.requireNonNull(context, "context must not be null");
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public boolean isTraceEnabled() {
        return context.isEnabled(name, LogLevel.TRACE, null);
    }

    @Override
    public boolean isDebugEnabled() {
        return context.isEnabled(name, LogLevel.DEBUG, null);
    }

    @Override
    public boolean isInfoEnabled() {
        return context.isEnabled(name, LogLevel.INFO, null);
    }

    @Override
    public boolean isWarnEnabled() {
        return context.isEnabled(name, LogLevel.WARN, null);
    }

    @Override
    public boolean isErrorEnabled() {
        return context.isEnabled(name, LogLevel.ERROR, null);
    }

    @Override
    public void trace(String message) {
        logInternal(LogLevel.TRACE, null, Collections.emptyMap(), null, message, null);
    }

    @Override
    public void debug(String message) {
        logInternal(LogLevel.DEBUG, null, Collections.emptyMap(), null, message, null);
    }

    @Override
    public void info(String message) {
        logInternal(LogLevel.INFO, null, Collections.emptyMap(), null, message, null);
    }

    @Override
    public void warn(String message) {
        logInternal(LogLevel.WARN, null, Collections.emptyMap(), null, message, null);
    }

    @Override
    public void error(String message) {
        logInternal(LogLevel.ERROR, null, Collections.emptyMap(), null, message, null);
    }

    @Override
    public void trace(String message, Object... args) {
        logInternal(LogLevel.TRACE, null, Collections.emptyMap(), null, message, args);
    }

    @Override
    public void debug(String message, Object... args) {
        logInternal(LogLevel.DEBUG, null, Collections.emptyMap(), null, message, args);
    }

    @Override
    public void info(String message, Object... args) {
        logInternal(LogLevel.INFO, null, Collections.emptyMap(), null, message, args);
    }

    @Override
    public void warn(String message, Object... args) {
        logInternal(LogLevel.WARN, null, Collections.emptyMap(), null, message, args);
    }

    @Override
    public void error(String message, Object... args) {
        logInternal(LogLevel.ERROR, null, Collections.emptyMap(), null, message, args);
    }

    @Override
    public void error(String message, Throwable throwable) {
        logInternal(LogLevel.ERROR, null, Collections.emptyMap(), throwable, message, null);
    }

    @Override
    public void log(LogLevel level, Marker marker, String message, Object... args) {
        logInternal(level, marker, Collections.emptyMap(), null, message, args);
    }

    @Override
    public void log(LogLevel level,
            Marker marker,
            Map<String, ?> fields,
            Throwable throwable,
            String message,
            Object... args) {
        logInternal(level, marker, fields, throwable, message, args);
    }

    private void logInternal(LogLevel level,
            Marker marker,
            Map<String, ?> fields,
            Throwable explicitThrowable,
            String message,
            Object[] args) {
        if (level == null || level == LogLevel.OFF || !context.isEnabled(name, level, marker)) {
            return;
        }

        Throwable throwable = explicitThrowable;
        Object[] effectiveArgs = args;
        if (throwable == null && args != null && args.length > 0
                && args[args.length - 1] instanceof Throwable trailing) {
            int placeholders = countPlaceholders(message);
            if (placeholders < args.length) {
                throwable = trailing;
                effectiveArgs = args.length == 1 ? null : Arrays.copyOf(args, args.length - 1);
            }
        }

        Map<String, String> mdcSnapshot = context.captureContext();
        String correlationKey = context.getConfiguration().getCorrelationKey();
        String correlationId = mdcSnapshot != null ? mdcSnapshot.get(correlationKey) : null;

        DefaultLogEvent event = DefaultLogEvent.builder()
                .timestamp(Instant.now())
                .level(level)
                .loggerName(name)
                .threadName(Thread.currentThread().getName())
                .message(message)
                .arguments(effectiveArgs)
                .throwable(throwable)
                .marker(marker)
                .mdcContext(mdcSnapshot)
                .fields(fields)
                .correlationId(correlationId)
                .build();

        context.dispatch(event);
    }

    private static int countPlaceholders(String message) {
        if (message == null || message.isEmpty()) {
            return 0;
        }
        int count = 0;
        int idx = 0;
        while ((idx = message.indexOf("{}", idx)) != -1) {
            if (idx == 0 || message.charAt(idx - 1) != '\\') {
                count++;
            }
            idx += 2;
        }
        return count;
    }
}
