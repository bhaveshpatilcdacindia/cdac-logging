package com.cdac.logging.core;

import com.cdac.logging.Logger;

import java.util.Objects;

/**
 * Factory creating and caching {@link DefaultLogger} instances within a {@link LoggerContext}.
 */
public final class DefaultLoggerFactory {

    private final LoggerContext context;

    public DefaultLoggerFactory(LoggerContext context) {
        this.context = Objects.requireNonNull(context, "context must not be null");
    }

    public Logger getLogger(String name) {
        return context.getRegistry().getOrCreate(name, loggerName -> new DefaultLogger(loggerName, context));
    }

    public Logger getLogger(Class<?> clazz) {
        Objects.requireNonNull(clazz, "clazz must not be null");
        return getLogger(clazz.getName());
    }
}
