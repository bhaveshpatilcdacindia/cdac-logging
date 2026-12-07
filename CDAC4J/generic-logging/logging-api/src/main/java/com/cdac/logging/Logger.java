package com.cdac.logging;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Public logging abstraction used by application code.
 *
 * <p>Implementations are provided behind {@link com.cdac.logging.spi.LoggingProvider}
 * so callers remain decoupled from concrete backends.
 */
public interface Logger {

    String getName();

    boolean isTraceEnabled();

    boolean isDebugEnabled();

    boolean isInfoEnabled();

    boolean isWarnEnabled();

    boolean isErrorEnabled();

    /**
     * Checks whether the given {@link LogLevel} is enabled for this logger.
     */
    default boolean isEnabled(LogLevel level) {
        if (level == null) {
            return false;
        }
        return switch (level) {
            case TRACE -> isTraceEnabled();
            case DEBUG -> isDebugEnabled();
            case INFO -> isInfoEnabled();
            case WARN -> isWarnEnabled();
            case ERROR -> isErrorEnabled();
            case OFF -> false;
        };
    }

    void trace(String message);

    void debug(String message);

    void info(String message);

    void warn(String message);

    void error(String message);

    void trace(String message, Object... args);

    void debug(String message, Object... args);

    void info(String message, Object... args);

    void warn(String message, Object... args);

    void error(String message, Object... args);

    void error(String message, Throwable throwable);

    default void trace(String message, Throwable throwable) {
        log(LogLevel.TRACE, null, Collections.emptyMap(), throwable, message);
    }

    default void debug(String message, Throwable throwable) {
        log(LogLevel.DEBUG, null, Collections.emptyMap(), throwable, message);
    }

    default void info(String message, Throwable throwable) {
        log(LogLevel.INFO, null, Collections.emptyMap(), throwable, message);
    }

    default void warn(String message, Throwable throwable) {
        log(LogLevel.WARN, null, Collections.emptyMap(), throwable, message);
    }

    /**
     * Logs a message with an optional {@link Marker} for structured categorization.
     */
    default void log(LogLevel level, Marker marker, String message, Object... args) {
        log(level, marker, Collections.emptyMap(), null, message, args);
    }

    /**
     * Unified structured logging hook supporting {@link Marker}, key-value fields, and {@link Throwable}.
     */
    default void log(LogLevel level,
                     Marker marker,
                     Map<String, ?> fields,
                     Throwable throwable,
                     String message,
                     Object... args) {
        if (level == null || !isEnabled(level)) {
            return;
        }
        if (throwable != null && level == LogLevel.ERROR && (args == null || args.length == 0)) {
            error(message, throwable);
            return;
        }
        switch (level) {
            case TRACE -> trace(message, args);
            case DEBUG -> debug(message, args);
            case INFO -> info(message, args);
            case WARN -> warn(message, args);
            case ERROR -> error(message, args);
            case OFF -> {
                // Disabled level; intentionally ignored.
            }
        }
    }

    default LogBuilder atLevel(LogLevel level) {
        if (level == null || !isEnabled(level)) {
            return NoopLogBuilder.INSTANCE;
        }
        return new DefaultFluentLogBuilder(this, level);
    }

    default LogBuilder atTrace() {
        return atLevel(LogLevel.TRACE);
    }

    default LogBuilder atDebug() {
        return atLevel(LogLevel.DEBUG);
    }

    default LogBuilder atInfo() {
        return atLevel(LogLevel.INFO);
    }

    default LogBuilder atWarn() {
        return atLevel(LogLevel.WARN);
    }

    default LogBuilder atError() {
        return atLevel(LogLevel.ERROR);
    }

    final class NoopLogBuilder implements LogBuilder {
        static final NoopLogBuilder INSTANCE = new NoopLogBuilder();

        @Override
        public LogBuilder marker(Marker marker) {
            return this;
        }

        @Override
        public LogBuilder field(String key, Object value) {
            return this;
        }

        @Override
        public LogBuilder fields(Map<String, ?> fields) {
            return this;
        }

        @Override
        public LogBuilder cause(Throwable throwable) {
            return this;
        }

        @Override
        public void log(String message) {
        }

        @Override
        public void log(String message, Object... args) {
        }
    }

    final class DefaultFluentLogBuilder implements LogBuilder {
        private final Logger logger;
        private final LogLevel level;
        private Marker marker;
        private Throwable throwable;
        private Map<String, Object> fields;

        DefaultFluentLogBuilder(Logger logger, LogLevel level) {
            this.logger = logger;
            this.level = level;
        }

        @Override
        public LogBuilder marker(Marker marker) {
            this.marker = marker;
            return this;
        }

        @Override
        public LogBuilder field(String key, Object value) {
            if (key != null && !key.isBlank()) {
                if (this.fields == null) {
                    this.fields = new LinkedHashMap<>();
                }
                this.fields.put(key, value);
            }
            return this;
        }

        @Override
        public LogBuilder fields(Map<String, ?> fields) {
            if (fields != null && !fields.isEmpty()) {
                if (this.fields == null) {
                    this.fields = new LinkedHashMap<>();
                }
                fields.forEach((k, v) -> {
                    if (k != null && !k.isBlank()) {
                        this.fields.put(k, v);
                    }
                });
            }
            return this;
        }

        @Override
        public LogBuilder cause(Throwable throwable) {
            this.throwable = throwable;
            return this;
        }

        @Override
        public void log(String message) {
            logger.log(level, marker, fields == null ? Collections.emptyMap() : fields, throwable, message);
        }

        @Override
        public void log(String message, Object... args) {
            logger.log(level, marker, fields == null ? Collections.emptyMap() : fields, throwable, message, args);
        }
    }
}
