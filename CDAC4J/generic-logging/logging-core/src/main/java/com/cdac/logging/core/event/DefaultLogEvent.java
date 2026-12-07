package com.cdac.logging.core.event;

import com.cdac.logging.LogEvent;
import com.cdac.logging.LogLevel;
import com.cdac.logging.Marker;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable {@link LogEvent} implementation produced by {@code DefaultLogger}.
 */
public final class DefaultLogEvent implements LogEvent {

    private static final Object[] EMPTY_ARGS = new Object[0];

    private final Instant timestamp;
    private final LogLevel level;
    private final String loggerName;
    private final String threadName;
    private final String message;
    private final Object[] arguments;
    private final Throwable throwable;
    private final Marker marker;
    private final Map<String, String> mdcContext;
    private final Map<String, Object> fields;
    private final String correlationId;

    private DefaultLogEvent(Builder builder) {
        this.timestamp = builder.timestamp != null ? builder.timestamp : Instant.now();
        this.level = Objects.requireNonNull(builder.level, "level must not be null");
        this.loggerName = Objects.requireNonNull(builder.loggerName, "loggerName must not be null");
        this.threadName = builder.threadName != null ? builder.threadName : Thread.currentThread().getName();
        this.message = builder.message;
        this.arguments = builder.arguments != null && builder.arguments.length > 0
                ? builder.arguments.clone()
                : EMPTY_ARGS;
        this.throwable = builder.throwable;
        this.marker = builder.marker;
        this.mdcContext = builder.mdcContext != null && !builder.mdcContext.isEmpty()
                ? Collections.unmodifiableMap(new LinkedHashMap<>(builder.mdcContext))
                : Collections.emptyMap();
        this.fields = builder.fields != null && !builder.fields.isEmpty()
                ? Collections.unmodifiableMap(new LinkedHashMap<>(builder.fields))
                : Collections.emptyMap();
        this.correlationId = (builder.correlationId == null || builder.correlationId.isBlank())
                ? null
                : builder.correlationId;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static Builder from(LogEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        return new Builder()
                .timestamp(event.getTimestamp())
                .level(event.getLevel())
                .loggerName(event.getLoggerName())
                .threadName(event.getThreadName())
                .message(event.getMessage())
                .arguments(event.getArguments())
                .throwable(event.getThrowable())
                .marker(event.getMarker())
                .mdcContext(event.getMdcContext())
                .fields(event.getFields())
                .correlationId(event.getCorrelationId());
    }

    @Override
    public Instant getTimestamp() {
        return timestamp;
    }

    @Override
    public LogLevel getLevel() {
        return level;
    }

    @Override
    public String getLoggerName() {
        return loggerName;
    }

    @Override
    public String getThreadName() {
        return threadName;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public Object[] getArguments() {
        return arguments.length == 0 ? EMPTY_ARGS : arguments.clone();
    }

    @Override
    public Throwable getThrowable() {
        return throwable;
    }

    @Override
    public Marker getMarker() {
        return marker;
    }

    @Override
    public Map<String, String> getMdcContext() {
        return mdcContext;
    }

    @Override
    public Map<String, Object> getFields() {
        return fields;
    }

    @Override
    public String getCorrelationId() {
        return correlationId;
    }

    public static final class Builder {
        private Instant timestamp;
        private LogLevel level;
        private String loggerName;
        private String threadName;
        private String message;
        private Object[] arguments;
        private Throwable throwable;
        private Marker marker;
        private Map<String, String> mdcContext;
        private Map<String, ?> fields;
        private String correlationId;

        public Builder timestamp(Instant timestamp) {
            this.timestamp = timestamp;
            return this;
        }

        public Builder level(LogLevel level) {
            this.level = level;
            return this;
        }

        public Builder loggerName(String loggerName) {
            this.loggerName = loggerName;
            return this;
        }

        public Builder threadName(String threadName) {
            this.threadName = threadName;
            return this;
        }

        public Builder message(String message) {
            this.message = message;
            return this;
        }

        public Builder arguments(Object... arguments) {
            this.arguments = arguments;
            return this;
        }

        public Builder throwable(Throwable throwable) {
            this.throwable = throwable;
            return this;
        }

        public Builder marker(Marker marker) {
            this.marker = marker;
            return this;
        }

        public Builder mdcContext(Map<String, String> mdcContext) {
            this.mdcContext = mdcContext;
            return this;
        }

        public Builder fields(Map<String, ?> fields) {
            this.fields = fields;
            return this;
        }

        public Builder correlationId(String correlationId) {
            this.correlationId = correlationId;
            return this;
        }

        public DefaultLogEvent build() {
            return new DefaultLogEvent(this);
        }
    }
}
