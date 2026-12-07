package com.cdac.logging.core;

import com.cdac.logging.Logger;

import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Thread-safe cache of {@link Logger} instances keyed by logger name.
 */
public final class LoggerRegistry {

    private final ConcurrentHashMap<String, Logger> loggers = new ConcurrentHashMap<>();

    public Logger getOrCreate(String name, Function<String, Logger> creator) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Logger name must not be null or blank");
        }
        Objects.requireNonNull(creator, "creator must not be null");
        return loggers.computeIfAbsent(name, creator);
    }

    public Logger get(String name) {
        return name == null ? null : loggers.get(name);
    }

    public Collection<Logger> getAll() {
        return Collections.unmodifiableCollection(loggers.values());
    }

    public void clear() {
        loggers.clear();
    }
}
