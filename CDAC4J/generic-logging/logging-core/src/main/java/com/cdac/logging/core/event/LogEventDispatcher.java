package com.cdac.logging.core.event;

import com.cdac.logging.LogEvent;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe fan-out dispatcher routing {@link LogEvent} instances to registered {@link LogEventHandler}s.
 */
public final class LogEventDispatcher {

    private final List<LogEventHandler> handlers = new CopyOnWriteArrayList<>();

    public void addHandler(LogEventHandler handler) {
        Objects.requireNonNull(handler, "handler must not be null");
        handlers.add(handler);
    }

    public void setHandlers(List<LogEventHandler> newHandlers) {
        Objects.requireNonNull(newHandlers, "newHandlers must not be null");
        List<LogEventHandler> oldHandlers = List.copyOf(handlers);
        handlers.clear();
        handlers.addAll(newHandlers);
        for (LogEventHandler old : oldHandlers) {
            if (!newHandlers.contains(old)) {
                safeClose(old);
            }
        }
    }

    public List<LogEventHandler> getHandlers() {
        return List.copyOf(handlers);
    }

    public void dispatch(LogEvent event) {
        if (event == null) {
            return;
        }
        for (LogEventHandler handler : handlers) {
            try {
                handler.handle(event);
            } catch (RuntimeException ex) {
                System.err.println("[generic-logging] Error in LogEventHandler: " + ex.getMessage());
            }
        }
    }

    public void closeAll() {
        List<LogEventHandler> snapshot = List.copyOf(handlers);
        handlers.clear();
        for (LogEventHandler handler : snapshot) {
            safeClose(handler);
        }
    }

    private static void safeClose(LogEventHandler handler) {
        try {
            handler.close();
        } catch (RuntimeException ex) {
            System.err.println("[generic-logging] Error closing LogEventHandler: " + ex.getMessage());
        }
    }
}
