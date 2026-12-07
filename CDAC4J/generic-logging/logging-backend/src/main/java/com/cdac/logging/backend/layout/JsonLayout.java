package com.cdac.logging.backend.layout;

import com.cdac.logging.LogEvent;
import com.cdac.logging.backend.formatter.MessageFormatter;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;

/**
 * Canonical JSON {@link Layout} serializing {@link LogEvent} instances according to
 * {@code spec/log-event-schema.json} (single-line NDJSON, zero third-party dependencies).
 */
public final class JsonLayout implements Layout {

    private static final DateTimeFormatter UTC_ISO = DateTimeFormatter.ISO_INSTANT.withZone(ZoneOffset.UTC);

    @Override
    public String getContentType() {
        return "application/x-ndjson";
    }

    @Override
    public String format(LogEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        StringBuilder sb = new StringBuilder(256);
        sb.append('{');
        appendStringField(sb, "schemaVersion", "1.0", false);
        appendStringField(sb, "timestamp", UTC_ISO.format(event.getTimestamp()), true);
        appendStringField(sb, "level", event.getLevel().name(), true);
        appendStringField(sb, "logger", event.getLoggerName(), true);

        String formattedMsg = MessageFormatter.format(event.getMessage(), event.getArguments());
        appendStringField(sb, "message", formattedMsg, true);

        if (event.getMessage() != null && event.getArguments() != null && event.getArguments().length > 0) {
            appendStringField(sb, "template", event.getMessage(), true);
        }
        if (event.getCorrelationId() != null && !event.getCorrelationId().isBlank()) {
            appendStringField(sb, "correlationId", event.getCorrelationId(), true);
        }
        if (event.getMarker() != null) {
            appendStringField(sb, "marker", event.getMarker().getName(), true);
        }
        if (event.getMdcContext() != null && !event.getMdcContext().isEmpty()) {
            sb.append(',');
            appendJsonString(sb, "context");
            sb.append(':');
            appendMap(sb, event.getMdcContext());
        }
        if (event.getFields() != null && !event.getFields().isEmpty()) {
            sb.append(',');
            appendJsonString(sb, "fields");
            sb.append(':');
            appendMap(sb, event.getFields());
        }
        if (event.getThrowable() != null) {
            Throwable err = event.getThrowable();
            sb.append(',');
            appendJsonString(sb, "error");
            sb.append(":{");
            appendStringField(sb, "type", err.getClass().getSimpleName(), false);
            appendStringField(sb, "message", err.getMessage() != null ? err.getMessage() : "", true);
            appendStringField(sb, "stacktrace", formatStackTrace(err), true);
            sb.append('}');
        }

        sb.append(',');
        appendJsonString(sb, "runtime");
        sb.append(":{");
        appendStringField(sb, "language", "java", false);
        appendStringField(sb, "thread", event.getThreadName(), true);
        sb.append('}');

        sb.append('}');
        sb.append(System.lineSeparator());
        return sb.toString();
    }

    private static String formatStackTrace(Throwable throwable) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        throwable.printStackTrace(pw);
        pw.flush();
        return sw.toString().trim();
    }

    private static void appendStringField(StringBuilder sb, String key, String value, boolean leadingComma) {
        if (leadingComma) {
            sb.append(',');
        }
        appendJsonString(sb, key);
        sb.append(':');
        appendJsonString(sb, value);
    }

    private static void appendMap(StringBuilder sb, Map<String, ?> map) {
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, ?> entry : map.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            appendJsonString(sb, entry.getKey());
            sb.append(':');
            appendValue(sb, entry.getValue());
        }
        sb.append('}');
    }

    private static void appendValue(StringBuilder sb, Object value) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof Boolean || value instanceof Number) {
            sb.append(value);
        } else if (value instanceof Map<?, ?> nestedMap) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : nestedMap.entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                appendJsonString(sb, String.valueOf(entry.getKey()));
                sb.append(':');
                appendValue(sb, entry.getValue());
            }
            sb.append('}');
        } else if (value instanceof Collection<?> col) {
            sb.append('[');
            boolean first = true;
            for (Object item : col) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                appendValue(sb, item);
            }
            sb.append(']');
        } else {
            appendJsonString(sb, String.valueOf(value));
        }
    }

    private static void appendJsonString(StringBuilder sb, String s) {
        if (s == null) {
            sb.append("null");
            return;
        }
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }
}
