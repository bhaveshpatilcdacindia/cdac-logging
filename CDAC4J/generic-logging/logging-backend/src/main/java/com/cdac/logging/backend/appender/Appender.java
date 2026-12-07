package com.cdac.logging.backend.appender;

import com.cdac.logging.LogEvent;
import com.cdac.logging.backend.layout.Layout;

/**
 * Output destination abstraction for writing formatted {@link LogEvent} instances
 * (e.g., console, file, or future HTTP/database destinations).
 */
public interface Appender {

    String getName();

    Layout getLayout();

    void start();

    void stop();

    boolean isStarted();

    void append(LogEvent event);
}
