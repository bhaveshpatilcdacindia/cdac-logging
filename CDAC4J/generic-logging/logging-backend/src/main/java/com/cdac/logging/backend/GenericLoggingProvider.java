package com.cdac.logging.backend;

import com.cdac.logging.Logger;
import com.cdac.logging.backend.config.BackendConfigurer;
import com.cdac.logging.core.LoggingManager;
import com.cdac.logging.core.configuration.ConfigurationLoader;
import com.cdac.logging.core.configuration.LoggingConfiguration;
import com.cdac.logging.spi.LoggingProvider;

import java.util.Objects;

/**
 * Default {@link LoggingProvider} SPI implementation backed by {@link LoggingManager}
 * and concrete console/file appenders.
 */
public final class GenericLoggingProvider implements LoggingProvider {

    private static final String PROVIDER_NAME = "generic-logging-backend";
    private static final String PROVIDER_VERSION = "1.0.0-SNAPSHOT";

    private volatile LoggingManager loggingManager;
    private Thread shutdownHook;

    @Override
    public String getName() {
        return PROVIDER_NAME;
    }

    @Override
    public String getVersion() {
        return PROVIDER_VERSION;
    }

    @Override
    public int getPriority() {
        return 100;
    }

    @Override
    public synchronized void initialize() {
        if (loggingManager != null) {
            return;
        }
        LoggingConfiguration config = ConfigurationLoader.loadDefault();
        LoggingManager manager = new LoggingManager(config);
        BackendConfigurer.configure(manager, config);
        this.loggingManager = manager;

        Thread hook = new Thread(this::shutdown, "generic-logging-shutdown");
        try {
            Runtime.getRuntime().addShutdownHook(hook);
            this.shutdownHook = hook;
        } catch (IllegalStateException ignored) {
            // JVM is already shutting down.
        }
    }

    /**
     * Applies a new configuration at runtime without recreating existing logger references.
     */
    public synchronized void reconfigure(LoggingConfiguration configuration) {
        Objects.requireNonNull(configuration, "configuration must not be null");
        ensureInitialized();
        BackendConfigurer.configure(loggingManager, configuration);
    }

    @Override
    public Logger getLogger(String name) {
        ensureInitialized();
        return loggingManager.getLogger(name);
    }

    @Override
    public synchronized void shutdown() {
        if (loggingManager != null) {
            loggingManager.shutdown();
            loggingManager = null;
        }
        if (shutdownHook != null) {
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException ignored) {
                // JVM is already shutting down; hook cannot be removed.
            }
            shutdownHook = null;
        }
    }

    private void ensureInitialized() {
        if (loggingManager == null) {
            initialize();
        }
    }
}
