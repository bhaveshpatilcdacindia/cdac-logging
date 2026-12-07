package com.cdac.logging.core.processor;

import com.cdac.logging.LogEvent;
import com.cdac.logging.core.event.DefaultLogEvent;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Redacts configured sensitive keys from structured {@code fields} and context attributes.
 */
public final class RedactProcessor implements LogEventProcessor {

    private final Set<String> redactKeys;
    private final String mask;

    public RedactProcessor(List<String> redactKeys, String mask) {
        this.redactKeys = redactKeys == null
                ? Set.of()
                : redactKeys.stream().map(String::toLowerCase).collect(Collectors.toUnmodifiableSet());
        this.mask = (mask == null || mask.isEmpty()) ? "***" : mask;
    }

    @Override
    public LogEvent process(LogEvent event) {
        if (event == null || redactKeys.isEmpty()) {
            return event;
        }
        boolean modified = false;
        Map<String, Object> newFields = null;
        if (!event.getFields().isEmpty()) {
            Map<String, Object> copy = new LinkedHashMap<>(event.getFields());
            for (String key : copy.keySet()) {
                if (redactKeys.contains(key.toLowerCase())) {
                    copy.put(key, mask);
                    modified = true;
                }
            }
            if (modified) {
                newFields = copy;
            }
        }

        boolean ctxModified = false;
        Map<String, String> newCtx = null;
        if (!event.getMdcContext().isEmpty()) {
            Map<String, String> copy = new LinkedHashMap<>(event.getMdcContext());
            for (String key : copy.keySet()) {
                if (redactKeys.contains(key.toLowerCase())) {
                    copy.put(key, mask);
                    ctxModified = true;
                }
            }
            if (ctxModified) {
                newCtx = copy;
            }
        }

        if (!modified && !ctxModified) {
            return event;
        }
        DefaultLogEvent.Builder builder = DefaultLogEvent.from(event);
        if (newFields != null) {
            builder.fields(newFields);
        }
        if (newCtx != null) {
            builder.mdcContext(newCtx);
        }
        return builder.build();
    }
}
