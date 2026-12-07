package com.cdac.logging.backend.layout;

import com.cdac.logging.LogEvent;
import com.cdac.logging.Marker;
import com.cdac.logging.backend.formatter.MessageFormatter;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Compiled token-based {@link Layout} supporting canonical conversion specifiers defined in
 * {@code spec/pattern-spec.md}: {@code %d{...}}, {@code %level}, {@code %thread}, {@code %logger},
 * {@code %msg}, {@code %marker}, {@code %mdc{key}}, {@code %correlationId}, {@code %fields}, and {@code %n}.
 */
public final class PatternLayout implements Layout {

    public static final String DEFAULT_PATTERN = "%d{yyyy-MM-dd HH:mm:ss} [%level] [%thread] %logger - %msg%n";
    private static final String DEFAULT_DATE_FORMAT = "yyyy-MM-dd HH:mm:ss";

    private final String pattern;
    private final List<TokenWriter> tokens;
    private final boolean suppressThrowable;

    public PatternLayout() {
        this(DEFAULT_PATTERN);
    }

    public PatternLayout(String pattern) {
        this.pattern = (pattern == null || pattern.isEmpty()) ? DEFAULT_PATTERN : pattern;
        this.suppressThrowable = this.pattern.contains("%nopex");
        this.tokens = compile(this.pattern);
    }

    public String getPattern() {
        return pattern;
    }

    @Override
    public String format(LogEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        StringBuilder sb = new StringBuilder(128);
        for (TokenWriter token : tokens) {
            token.write(event, sb);
        }
        if (!suppressThrowable && event.getThrowable() != null) {
            appendStackTrace(event.getThrowable(), sb);
        }
        return sb.toString();
    }

    private static void appendStackTrace(Throwable throwable, StringBuilder sb) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        throwable.printStackTrace(pw);
        pw.flush();
        String trace = sw.toString();
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') {
            sb.append(System.lineSeparator());
        }
        sb.append(trace);
    }

    private static List<TokenWriter> compile(String pattern) {
        List<TokenWriter> compiled = new ArrayList<>();
        StringBuilder literal = new StringBuilder();
        int i = 0;
        int len = pattern.length();

        while (i < len) {
            char c = pattern.charAt(i);
            if (c != '%') {
                literal.append(c);
                i++;
                continue;
            }

            if (i + 1 < len && pattern.charAt(i + 1) == '%') {
                literal.append('%');
                i += 2;
                continue;
            }

            if (literal.length() > 0) {
                String text = literal.toString();
                compiled.add((event, out) -> out.append(text));
                literal.setLength(0);
            }

            int tokenStart = i + 1;
            int tokenEnd = tokenStart;
            while (tokenEnd < len && Character.isLetter(pattern.charAt(tokenEnd))) {
                tokenEnd++;
            }
            String name = pattern.substring(tokenStart, tokenEnd);
            String option = null;

            if (tokenEnd < len && pattern.charAt(tokenEnd) == '{') {
                int closeBrace = pattern.indexOf('}', tokenEnd + 1);
                if (closeBrace != -1) {
                    option = pattern.substring(tokenEnd + 1, closeBrace);
                    i = closeBrace + 1;
                } else {
                    i = tokenEnd;
                }
            } else {
                i = tokenEnd;
            }

            compiled.add(buildTokenWriter(name, option));
        }

        if (literal.length() > 0) {
            String text = literal.toString();
            compiled.add((event, out) -> out.append(text));
        }
        return List.copyOf(compiled);
    }

    private static TokenWriter buildTokenWriter(String name, String option) {
        return switch (name) {
            case "d", "date" -> {
                String datePattern = (option == null || option.isBlank()) ? DEFAULT_DATE_FORMAT : option;
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern(datePattern)
                        .withZone(ZoneId.systemDefault());
                yield (event, out) -> out.append(formatter.format(event.getTimestamp()));
            }
            case "level", "p" -> (event, out) -> out.append(event.getLevel().name());
            case "thread", "t" -> (event, out) -> out.append(event.getThreadName());
            case "logger", "c" -> (event, out) -> out.append(event.getLoggerName());
            case "msg", "m" -> (event, out) ->
                    out.append(MessageFormatter.format(event.getMessage(), event.getArguments()));
            case "marker" -> (event, out) -> {
                Marker marker = event.getMarker();
                if (marker != null) {
                    out.append(marker.getName());
                }
            };
            case "correlationId" -> (event, out) -> {
                String cid = event.getCorrelationId();
                if (cid != null) {
                    out.append(cid);
                }
            };
            case "fields" -> (event, out) -> {
                Map<String, Object> fields = event.getFields();
                if (fields != null && !fields.isEmpty()) {
                    out.append(new TreeMap<>(fields));
                }
            };
            case "mdc", "X" -> {
                if (option == null || option.isBlank()) {
                    yield (event, out) -> {
                        Map<String, String> mdc = event.getMdcContext();
                        if (mdc != null && !mdc.isEmpty()) {
                            out.append(new TreeMap<>(mdc));
                        }
                    };
                }
                yield (event, out) -> {
                    Map<String, String> mdc = event.getMdcContext();
                    if (mdc != null) {
                        String val = mdc.get(option);
                        if (val != null) {
                            out.append(val);
                        }
                    }
                };
            }
            case "n" -> (event, out) -> out.append(System.lineSeparator());
            case "nopex" -> (event, out) -> {
                // Suppresses automatic stack-trace emission.
            };
            default -> {
                String raw = "%" + name + (option != null ? "{" + option + "}" : "");
                yield (event, out) -> out.append(raw);
            }
        };
    }

    @FunctionalInterface
    private interface TokenWriter {
        void write(LogEvent event, StringBuilder out);
    }
}
