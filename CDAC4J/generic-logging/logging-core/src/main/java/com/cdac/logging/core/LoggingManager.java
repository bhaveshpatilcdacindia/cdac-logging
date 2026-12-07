package com.cdac.logging.core;

import com.cdac.logging.Logger;
import com.cdac.logging.core.configuration.ConfigurationLoader;
import com.cdac.logging.core.configuration.LoggingConfiguration;
import com.cdac.logging.core.event.LogEventHandler;
import com.cdac.logging.core.filter.LogFilter;
import com.cdac.logging.core.processor.LogEventProcessor;

import java.util.List;
import java.util.Objects;

/**
 * Manages the lifecycle of a {@link LoggerContext} and {@link DefaultLoggerFactory}.
 */
public final class LoggingManager {

    private final LoggerContext context;
    private final DefaultLoggerFactory loggerFactory;

    public LoggingManager() {
        this(ConfigurationLoader.loadDefault());
    }

    public LoggingManager(LoggingConfiguration configuration) {
        this.context = new LoggerContext(Objects.requireNonNull(configuration, "configuration must not be null"));
        this.loggerFactory = new DefaultLoggerFactory(this.context);
    }

    public LoggerContext getContext() {
        return context;
    }

    public DefaultLoggerFactory getLoggerFactory() {
        return loggerFactory;
    }

    public Logger getLogger(String name) {
        return loggerFactory.getLogger(name);
    }

    public void reconfigure(LoggingConfiguration newConfiguration, List<LogEventHandler> handlers) {
        reconfigure(newConfiguration, handlers, null, null);
    }

    public void reconfigure(LoggingConfiguration newConfiguration,
                            List<LogEventHandler> handlers,
                            List<LogFilter> filters,
                            List<LogEventProcessor> processors) {
        context.updateConfiguration(newConfiguration);
        if (filters != null) {
            context.setFilters(filters);
        }
        if (processors != null) {
            context.setProcessors(processors);
        }
        if (handlers != null) {
            context.setHandlers(handlers);
        }
    }

    public void shutdown() {
        context.shutdown();
    }
}
