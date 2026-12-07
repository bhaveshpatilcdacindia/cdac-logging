package com.cdac.logging.core.filter;

import com.cdac.logging.LogEvent;

import java.util.Objects;

/**
 * Filter matching structured event {@code fields} against an expected value.
 */
public final class FieldFilter implements LogFilter {

    private final String fieldKey;
    private final String expectedValue;
    private final MarkerFilter.Mode mode;

    public FieldFilter(String fieldKey, String expectedValue, MarkerFilter.Mode mode) {
        if (fieldKey == null || fieldKey.isBlank()) {
            throw new IllegalArgumentException("fieldKey must not be blank");
        }
        this.fieldKey = fieldKey.trim();
        this.expectedValue = expectedValue;
        this.mode = Objects.requireNonNull(mode, "mode must not be null");
    }

    @Override
    public boolean accept(LogEvent event) {
        if (event == null) {
            return false;
        }
        Object actual = event.getFields().get(fieldKey);
        boolean matched = expectedValue == null
                ? actual != null
                : actual != null && expectedValue.equals(String.valueOf(actual));
        return mode == MarkerFilter.Mode.ALLOW ? matched : !matched;
    }
}
