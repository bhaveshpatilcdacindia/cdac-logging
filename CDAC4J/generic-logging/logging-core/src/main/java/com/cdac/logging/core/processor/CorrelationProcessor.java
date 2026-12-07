package com.cdac.logging.core.processor;

import com.cdac.logging.LogEvent;
import com.cdac.logging.core.event.DefaultLogEvent;

import java.util.Map;

/**
 * Ensures {@link LogEvent#getCorrelationId()} is populated from the event context map
 * using the configured correlation key (default {@code correlationId}).
 */
public final class CorrelationProcessor implements LogEventProcessor {

    private final String correlationKey;

    public CorrelationProcessor(String correlationKey) {
        this.correlationKey = (correlationKey == null || correlationKey.isBlank())
                ? "correlationId"
                : correlationKey.trim();
    }

    @Override
    public LogEvent process(LogEvent event) {
        if (event == null || (event.getCorrelationId() != null && !event.getCorrelationId().isBlank())) {
            return event;
        }
        Map<String, String> ctx = event.getMdcContext();
        if (ctx == null || ctx.isEmpty()) {
            return event;
        }
        String cid = ctx.get(correlationKey);
        if (cid == null || cid.isBlank()) {
            return event;
        }
        return DefaultLogEvent.from(event).correlationId(cid).build();
    }
}
