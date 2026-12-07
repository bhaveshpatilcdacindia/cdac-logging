package com.cdac.logging.core.filter;

import com.cdac.logging.LogEvent;
import com.cdac.logging.LogLevel;
import com.cdac.logging.Marker;

import java.util.Objects;

/**
 * Filter matching log events by {@link Marker} name in {@code ALLOW} or {@code DENY} mode.
 */
public final class MarkerFilter implements LogFilter {

    public enum Mode {
        ALLOW,
        DENY
    }

    private final String markerName;
    private final Mode mode;

    public MarkerFilter(String markerName, Mode mode) {
        if (markerName == null || markerName.isBlank()) {
            throw new IllegalArgumentException("markerName must not be blank");
        }
        this.markerName = markerName.trim();
        this.mode = Objects.requireNonNull(mode, "mode must not be null");
    }

    @Override
    public boolean isEnabled(String loggerName, LogLevel level, Marker marker) {
        if (marker == null) {
            return mode == Mode.DENY;
        }
        boolean matched = marker.getName().equals(markerName);
        return mode == Mode.ALLOW ? matched : !matched;
    }

    @Override
    public boolean accept(LogEvent event) {
        if (event == null) {
            return false;
        }
        return isEnabled(event.getLoggerName(), event.getLevel(), event.getMarker());
    }
}
