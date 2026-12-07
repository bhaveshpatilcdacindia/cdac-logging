package com.cdac.logging.spi;

import com.cdac.logging.Logger;

/**
 * Service Provider Interface (SPI) discovered via {@link java.util.ServiceLoader}.
 *
 * <p>Backend implementations register an implementation in
 * {@code META-INF/services/com.cdac.logging.spi.LoggingProvider}.
 */
public interface LoggingProvider {

    /**
     * Human-readable provider identifier.
     */
    String getName();

    /**
     * Provider implementation version.
     */
    String getVersion();

    /**
     * Priority used when multiple providers are discovered on the classpath (higher wins).
     */
    default int getPriority() {
        return 0;
    }

    /**
     * Initializes provider resources before serving loggers.
     */
    default void initialize() {
    }

    /**
     * Releases provider resources such as open file handles.
     */
    default void shutdown() {
    }

    /**
     * Returns a {@link Logger} instance for the specified logger name.
     */
    Logger getLogger(String name);
}
