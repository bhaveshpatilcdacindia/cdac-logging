package com.cdac.logging.backend.appender;

import com.cdac.logging.LogEvent;
import com.cdac.logging.backend.layout.Layout;
import com.cdac.logging.backend.layout.PatternLayout;

import java.io.PrintStream;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe {@link Appender} writing formatted log lines to a {@link PrintStream}
 * (defaulting to {@link System#out}).
 */
public final class ConsoleAppender implements Appender {

    private final String name;
    private final Layout layout;
    private final PrintStream target;
    private final ReentrantLock writeLock = new ReentrantLock();
    private volatile boolean started;

    public ConsoleAppender() {
        this("CONSOLE", new PatternLayout(), System.out);
    }

    public ConsoleAppender(Layout layout) {
        this("CONSOLE", layout, System.out);
    }

    public ConsoleAppender(String name, Layout layout, PrintStream target) {
        this.name = Objects.requireNonNull(name, "name must not be null");
        this.layout = Objects.requireNonNull(layout, "layout must not be null");
        this.target = Objects.requireNonNull(target, "target must not be null");
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Layout getLayout() {
        return layout;
    }

    @Override
    public void start() {
        started = true;
    }

    @Override
    public void stop() {
        started = false;
        writeLock.lock();
        try {
            target.flush();
        } finally {
            writeLock.unlock();
        }
    }

    @Override
    public boolean isStarted() {
        return started;
    }

    @Override
    public void append(LogEvent event) {
        if (!started || event == null) {
            return;
        }
        String formatted = layout.format(event);
        writeLock.lock();
        try {
            target.print(formatted);
            target.flush();
        } finally {
            writeLock.unlock();
        }
    }
}
