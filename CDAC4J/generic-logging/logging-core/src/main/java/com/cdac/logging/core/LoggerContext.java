package com.cdac.logging.core;

import com.cdac.logging.LogEvent;
import com.cdac.logging.LogLevel;
import com.cdac.logging.Marker;
import com.cdac.logging.core.configuration.DefaultConfiguration;
import com.cdac.logging.core.configuration.LoggingConfiguration;
import com.cdac.logging.core.event.LogEventDispatcher;
import com.cdac.logging.core.event.LogEventHandler;
import com.cdac.logging.core.filter.LevelFilter;
import com.cdac.logging.core.filter.LogFilter;
import com.cdac.logging.core.processor.LogEventProcessor;
import com.cdac.logging.spi.ContextProvider;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Central runtime context holding configuration, logger registry, active
 * filters,
 * event processors, context provider, and the event dispatcher.
 */
public final class LoggerContext {

    private volatile LoggingConfiguration configuration;
    private volatile ContextProvider contextProvider = ContextProvider.mdcDefault();
    private final LoggerRegistry registry;
    private final LevelFilter levelFilter;
    private final List<LogFilter> filters = new CopyOnWriteArrayList<>();
    private final List<LogEventProcessor> processors = new CopyOnWriteArrayList<>();
    private final LogEventDispatcher dispatcher = new LogEventDispatcher();

    public LoggerContext() {
        this(DefaultConfiguration.defaults());
    }

    public LoggerContext(LoggingConfiguration configuration) {
        this.configuration = Objects.requireNonNull(configuration, "configuration must not be null");
        this.registry = new LoggerRegistry();
        this.levelFilter = new LevelFilter(this.configuration);
        this.filters.add(this.levelFilter);
    }

    public LoggingConfiguration getConfiguration() {
        return configuration;
    }

    public void updateConfiguration(LoggingConfiguration newConfiguration) {
        Objects.requireNonNull(newConfiguration, "newConfiguration must not be null");
        this.configuration = newConfiguration;
        this.levelFilter.updateConfiguration(newConfiguration);
    }

    public LoggerRegistry getRegistry() {
        return registry;
    }

    public void setContextProvider(ContextProvider contextProvider) {
        this.contextProvider = Objects.requireNonNull(contextProvider, "contextProvider must not be null");
    }

    public Map<String, String> captureContext() {
        Map<String, String> ctx = contextProvider.getContext();
        return ctx != null ? ctx : Collections.emptyMap();
    }

    public void addFilter(LogFilter filter) {
        Objects.requireNonNull(filter, "filter must not be null");
        filters.add(filter);
    }

    public void setFilters(List<LogFilter> customFilters) {
        Objects.requireNonNull(customFilters, "customFilters must not be null");
        filters.clear();
        filters.add(levelFilter);
        for (LogFilter f : customFilters) {
            if (f != null && !(f instanceof LevelFilter)) {
                filters.add(f);
            }
        }
    }

    public void addProcessor(LogEventProcessor processor) {
        Objects.requireNonNull(processor, "processor must not be null");
        processors.add(processor);
    }

    public void setProcessors(List<LogEventProcessor> newProcessors) {
        Objects.requireNonNull(newProcessors, "newProcessors must not be null");
        processors.clear();
        processors.addAll(newProcessors);
    }

    public void addHandler(LogEventHandler handler) {
        dispatcher.addHandler(handler);
    }

    public void setHandlers(List<LogEventHandler> handlers) {
        dispatcher.setHandlers(handlers);
    }

    public boolean isEnabled(String loggerName, LogLevel level, Marker marker) {
        for (LogFilter filter : filters) {
            if (!filter.isEnabled(loggerName, level, marker)) {
                return false;
            }
        }
        return true;
    }

    public void dispatch(LogEvent event) {
        if (event == null) {
            return;
        }
        LogEvent current = event;
        for (LogEventProcessor processor : processors) {
            current = processor.process(current);
            if (current == null) {
                return;
            }
        }
        for (LogFilter filter : filters) {
            if (!filter.accept(current)) {
                return;
            }
        }
        dispatcher.dispatch(current);
    }

    public void shutdown() {
        dispatcher.closeAll();
        registry.clear();
    }
}
