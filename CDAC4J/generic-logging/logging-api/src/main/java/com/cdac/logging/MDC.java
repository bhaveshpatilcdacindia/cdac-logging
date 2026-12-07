package com.cdac.logging;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Thread-local Mapped Diagnostic Context (MDC) for attaching contextual key-value pairs
 * such as request IDs or user IDs to log events emitted on the current thread.
 */
public final class MDC {

    private static final ThreadLocal<Map<String, String>> CONTEXT =
            ThreadLocal.withInitial(HashMap::new);

    private MDC() {
    }

    public static void put(String key, String value) {
        Objects.requireNonNull(key, "MDC key must not be null");
        if (value == null) {
            remove(key);
            return;
        }
        CONTEXT.get().put(key, value);
    }

    public static String get(String key) {
        if (key == null) {
            return null;
        }
        return CONTEXT.get().get(key);
    }

    public static void remove(String key) {
        if (key == null) {
            return;
        }
        Map<String, String> map = CONTEXT.get();
        map.remove(key);
        if (map.isEmpty()) {
            CONTEXT.remove();
        }
    }

    public static void clear() {
        CONTEXT.remove();
    }

    /**
     * Returns an immutable snapshot of the current thread's diagnostic context.
     */
    public static Map<String, String> getCopyOfContextMap() {
        Map<String, String> current = CONTEXT.get();
        if (current.isEmpty()) {
            return Collections.emptyMap();
        }
        return Collections.unmodifiableMap(new HashMap<>(current));
    }

    /**
     * Replaces the current thread's diagnostic context with a copy of {@code contextMap}.
     */
    public static void setContextMap(Map<String, String> contextMap) {
        if (contextMap == null || contextMap.isEmpty()) {
            CONTEXT.remove();
            return;
        }
        CONTEXT.set(new HashMap<>(contextMap));
    }

    /**
     * Puts a key-value pair and returns an {@link AutoCloseable} handle that restores the previous value on close.
     */
    public static CloseableEntry putCloseable(String key, String value) {
        String previous = get(key);
        put(key, value);
        return () -> {
            if (previous == null) {
                remove(key);
            } else {
                put(key, previous);
            }
        };
    }

    @FunctionalInterface
    public interface CloseableEntry extends AutoCloseable {
        @Override
        void close();
    }
}
