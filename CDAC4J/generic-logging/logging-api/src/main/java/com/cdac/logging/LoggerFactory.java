package com.cdac.logging;

import com.cdac.logging.exception.LoggingException;
import com.cdac.logging.spi.LoggingProvider;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

/**
 * Primary entry point for obtaining {@link Logger} instances.
 *
 * <p>Discovers an available {@link LoggingProvider} via {@link ServiceLoader} without
 * hard-coding or directly referencing backend classes.
 */
public final class LoggerFactory {

    private static volatile LoggingProvider activeProvider;
    private static final Object INIT_LOCK = new Object();

    private LoggerFactory() {
    }

    /**
     * Returns a logger named after the supplied class.
     */
    public static Logger getLogger(Class<?> clazz) {
        Objects.requireNonNull(clazz, "Logger class must not be null");
        return getLogger(clazz.getName());
    }

    /**
     * Returns a logger bound to the given name.
     */
    public static Logger getLogger(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Logger name must not be null or blank");
        }
        return getProvider().getLogger(name);
    }

    /**
     * Returns the active {@link LoggingProvider}, initializing provider discovery on first access.
     */
    public static LoggingProvider getProvider() {
        LoggingProvider current = activeProvider;
        if (current != null) {
            return current;
        }
        synchronized (INIT_LOCK) {
            if (activeProvider == null) {
                activeProvider = discoverProvider();
            }
            return activeProvider;
        }
    }

    /**
     * Resets the cached provider so discovery can re-run (primarily intended for testing).
     */
    static void reset() {
        synchronized (INIT_LOCK) {
            if (activeProvider != null) {
                activeProvider.shutdown();
                activeProvider = null;
            }
        }
    }

    private static LoggingProvider discoverProvider() {
        List<LoggingProvider> providers = new ArrayList<>();
        try {
            ServiceLoader<LoggingProvider> loader = ServiceLoader.load(LoggingProvider.class);
            for (LoggingProvider provider : loader) {
                providers.add(provider);
            }
        } catch (ServiceConfigurationError err) {
            throw new LoggingException("Failed to load LoggingProvider via ServiceLoader", err);
        }

        if (providers.isEmpty()) {
            System.err.println("[generic-logging] WARNING: No LoggingProvider found on classpath. Using NO-OP logger.");
            return new NopLoggingProvider();
        }

        providers.sort(Comparator.comparingInt(LoggingProvider::getPriority).reversed());
        LoggingProvider selected = providers.get(0);
        if (providers.size() > 1) {
            System.err.println("[generic-logging] INFO: Multiple LoggingProviders found; selected '"
                    + selected.getName() + "' (priority " + selected.getPriority() + ").");
        }

        try {
            selected.initialize();
        } catch (RuntimeException ex) {
            throw new LoggingException("Failed to initialize LoggingProvider: " + selected.getName(), ex);
        }
        return selected;
    }

    private static final class NopLoggingProvider implements LoggingProvider {
        @Override
        public String getName() {
            return "nop";
        }

        @Override
        public String getVersion() {
            return "1.0.0";
        }

        @Override
        public Logger getLogger(String name) {
            return new NopLogger(name);
        }
    }

    private static final class NopLogger implements Logger {
        private final String name;

        private NopLogger(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public boolean isTraceEnabled() {
            return false;
        }

        @Override
        public boolean isDebugEnabled() {
            return false;
        }

        @Override
        public boolean isInfoEnabled() {
            return false;
        }

        @Override
        public boolean isWarnEnabled() {
            return false;
        }

        @Override
        public boolean isErrorEnabled() {
            return false;
        }

        @Override
        public void trace(String message) {
        }

        @Override
        public void debug(String message) {
        }

        @Override
        public void info(String message) {
        }

        @Override
        public void warn(String message) {
        }

        @Override
        public void error(String message) {
        }

        @Override
        public void trace(String message, Object... args) {
        }

        @Override
        public void debug(String message, Object... args) {
        }

        @Override
        public void info(String message, Object... args) {
        }

        @Override
        public void warn(String message, Object... args) {
        }

        @Override
        public void error(String message, Object... args) {
        }

        @Override
        public void error(String message, Throwable throwable) {
        }
    }
}
