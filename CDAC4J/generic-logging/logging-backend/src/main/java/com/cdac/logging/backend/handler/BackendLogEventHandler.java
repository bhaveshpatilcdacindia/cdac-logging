package com.cdac.logging.backend.handler;

import com.cdac.logging.LogEvent;
import com.cdac.logging.LogLevel;
import com.cdac.logging.backend.appender.Appender;
import com.cdac.logging.core.event.LogEventHandler;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Bridges {@code logging-core} {@link LogEventHandler} dispatch into backend
 * {@link Appender}s,
 * enforcing optional per-appender {@link LogLevel} thresholds.
 */
public final class BackendLogEventHandler implements LogEventHandler {

    public record AppenderBinding(Appender appender, LogLevel threshold) {
        public AppenderBinding {
            Objects.requireNonNull(appender, "appender must not be null");
        }

        public boolean accepts(LogLevel level) {
            return threshold == null || level.isEnabledFor(threshold);
        }
    }

    private final List<AppenderBinding> bindings = new CopyOnWriteArrayList<>();

    public BackendLogEventHandler(List<Appender> appenders) {
        Objects.requireNonNull(appenders, "appenders must not be null");
        for (Appender appender : appenders) {
            addBinding(new AppenderBinding(appender, null));
        }
    }

    public static BackendLogEventHandler fromBindings(List<AppenderBinding> appenderBindings) {
        Objects.requireNonNull(appenderBindings, "appenderBindings must not be null");
        BackendLogEventHandler handler = new BackendLogEventHandler(List.of());
        for (AppenderBinding binding : appenderBindings) {
            handler.addBinding(binding);
        }
        return handler;
    }

    private void addBinding(AppenderBinding binding) {
        if (!binding.appender().isStarted()) {
            binding.appender().start();
        }
        bindings.add(binding);
    }

    public List<Appender> getAppenders() {
        return bindings.stream().map(AppenderBinding::appender).toList();
    }

    @Override
    public void handle(LogEvent event) {
        if (event == null) {
            return;
        }
        for (AppenderBinding binding : bindings) {
            if (binding.accepts(event.getLevel())) {
                binding.appender().append(event);
            }
        }
    }

    @Override
    public void close() {
        for (AppenderBinding binding : bindings) {
            try {
                binding.appender().stop();
            } catch (RuntimeException ex) {
                System.err.println("[generic-logging] Failed to stop appender '"
                        + binding.appender().getName() + "': " + ex.getMessage());
            }
        }
        bindings.clear();
    }
}
