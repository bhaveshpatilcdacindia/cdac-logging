package com.cdac.logging.core.configuration;

import com.cdac.logging.exception.LoggingException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Zero-dependency parser for the canonical logging configuration YAML subset
 * (and JSON, which is valid YAML 1.2). Supports nested maps, block/flow lists,
 * quoted/unquoted scalars, booleans, numbers, and {@code #} comments.
 */
public final class YamlSubsetParser {

    private YamlSubsetParser() {
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String content) {
        if (content == null || content.isBlank()) {
            return new LinkedHashMap<>();
        }
        String trimmed = content.trim();
        if (trimmed.startsWith("{")) {
            Object parsed = new JsonReader(trimmed).readValue();
            if (parsed instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
            throw new LoggingException("Expected root JSON object in configuration");
        }
        List<Line> lines = tokenizeLines(content);
        if (lines.isEmpty()) {
            return new LinkedHashMap<>();
        }
        ParseCursor cursor = new ParseCursor(lines);
        Object root = parseBlock(cursor, lines.get(0).indent);
        if (root instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        throw new LoggingException("Expected root YAML mapping in configuration");
    }

    private static Object parseBlock(ParseCursor cursor, int expectedIndent) {
        if (!cursor.hasNext()) {
            return new LinkedHashMap<String, Object>();
        }
        Line first = cursor.peek();
        if (first.text.startsWith("- ") || first.text.equals("-")) {
            return parseList(cursor, expectedIndent);
        }
        return parseMap(cursor, expectedIndent);
    }

    private static Map<String, Object> parseMap(ParseCursor cursor, int baseIndent) {
        Map<String, Object> map = new LinkedHashMap<>();
        while (cursor.hasNext()) {
            Line line = cursor.peek();
            if (line.indent < baseIndent || line.text.startsWith("- ") || line.text.equals("-")) {
                break;
            }
            if (line.indent > baseIndent) {
                throw new LoggingException("Unexpected indentation on line " + line.lineNumber + ": " + line.text);
            }
            cursor.next();
            int colonIdx = findUnquotedColon(line.text);
            if (colonIdx <= 0) {
                throw new LoggingException("Invalid YAML key/value on line " + line.lineNumber + ": " + line.text);
            }
            String key = unquote(line.text.substring(0, colonIdx).trim());
            String rest = line.text.substring(colonIdx + 1).trim();
            if (!rest.isEmpty()) {
                map.put(key, parseInlineValue(rest));
            } else if (cursor.hasNext() && cursor.peek().indent > baseIndent) {
                map.put(key, parseBlock(cursor, cursor.peek().indent));
            } else if (cursor.hasNext() && cursor.peek().indent == baseIndent
                    && (cursor.peek().text.startsWith("- ") || cursor.peek().text.equals("-"))) {
                // Allow zero-indented list items under a mapping key (standard YAML style).
                map.put(key, parseList(cursor, baseIndent));
            } else {
                map.put(key, new LinkedHashMap<String, Object>());
            }
        }
        return map;
    }

    private static List<Object> parseList(ParseCursor cursor, int baseIndent) {
        List<Object> list = new ArrayList<>();
        while (cursor.hasNext()) {
            Line line = cursor.peek();
            if (line.indent < baseIndent || (!line.text.startsWith("- ") && !line.text.equals("-"))) {
                break;
            }
            if (line.indent > baseIndent) {
                break;
            }
            cursor.next();
            String afterDash = line.text.length() == 1 ? "" : line.text.substring(2).trim();
            if (afterDash.isEmpty()) {
                if (cursor.hasNext() && cursor.peek().indent > baseIndent) {
                    list.add(parseBlock(cursor, cursor.peek().indent));
                } else {
                    list.add(null);
                }
                continue;
            }
            int colonIdx = findUnquotedColon(afterDash);
            if (colonIdx > 0) {
                Map<String, Object> itemMap = new LinkedHashMap<>();
                String key = unquote(afterDash.substring(0, colonIdx).trim());
                String valStr = afterDash.substring(colonIdx + 1).trim();
                int itemIndent = line.indent + 2;
                if (!valStr.isEmpty()) {
                    itemMap.put(key, parseInlineValue(valStr));
                } else if (cursor.hasNext() && cursor.peek().indent > itemIndent) {
                    itemMap.put(key, parseBlock(cursor, cursor.peek().indent));
                } else {
                    itemMap.put(key, new LinkedHashMap<String, Object>());
                }
                if (cursor.hasNext() && cursor.peek().indent >= itemIndent
                        && !cursor.peek().text.startsWith("- ")) {
                    Map<String, Object> restMap = parseMap(cursor, cursor.peek().indent);
                    itemMap.putAll(restMap);
                }
                list.add(itemMap);
            } else {
                list.add(parseInlineValue(afterDash));
            }
        }
        return list;
    }

    private static Object parseInlineValue(String raw) {
        if (raw.startsWith("[") || raw.startsWith("{")) {
            return new JsonReader(raw).readValue();
        }
        if ((raw.startsWith("\"") && raw.endsWith("\"") && raw.length() >= 2)
                || (raw.startsWith("'") && raw.endsWith("'") && raw.length() >= 2)) {
            return unquote(raw);
        }
        if ("null".equalsIgnoreCase(raw) || "~".equals(raw)) {
            return null;
        }
        if ("true".equalsIgnoreCase(raw)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(raw)) {
            return Boolean.FALSE;
        }
        try {
            if (raw.contains(".")) {
                return Double.parseDouble(raw);
            }
            return Long.parseLong(raw);
        } catch (NumberFormatException ignored) {
            return raw;
        }
    }

    private static int findUnquotedColon(String line) {
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
            } else if (c == '"' && !inSingle && (i == 0 || line.charAt(i - 1) != '\\')) {
                inDouble = !inDouble;
            } else if (c == ':' && !inSingle && !inDouble) {
                if (i + 1 == line.length() || Character.isWhitespace(line.charAt(i + 1))) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String unquote(String s) {
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            String inner = s.substring(1, s.length() - 1);
            return inner.replace("\\\"", "\"").replace("\\\\", "\\")
                    .replace("\\n", "\n").replace("\\t", "\t");
        }
        if (s.length() >= 2 && s.startsWith("'") && s.endsWith("'")) {
            return s.substring(1, s.length() - 1).replace("''", "'");
        }
        return s;
    }

    private static List<Line> tokenizeLines(String content) {
        String[] rawLines = content.split("\\r?\\n");
        List<Line> result = new ArrayList<>();
        for (int idx = 0; idx < rawLines.length; idx++) {
            String stripped = stripComment(rawLines[idx]);
            if (stripped.isBlank()) {
                continue;
            }
            int indent = 0;
            while (indent < stripped.length() && stripped.charAt(indent) == ' ') {
                indent++;
            }
            String text = stripped.substring(indent).trim();
            if ("---".equals(text) || "...".equals(text)) {
                continue;
            }
            result.add(new Line(idx + 1, indent, text));
        }
        return result;
    }

    private static String stripComment(String line) {
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
            } else if (c == '"' && !inSingle && (i == 0 || line.charAt(i - 1) != '\\')) {
                inDouble = !inDouble;
            } else if (c == '#' && !inSingle && !inDouble && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private record Line(int lineNumber, int indent, String text) {
    }

    private static final class ParseCursor {
        private final List<Line> lines;
        private int pos = 0;

        ParseCursor(List<Line> lines) {
            this.lines = lines;
        }

        boolean hasNext() {
            return pos < lines.size();
        }

        Line peek() {
            return lines.get(pos);
        }

        Line next() {
            return lines.get(pos++);
        }
    }

    /**
     * Minimal recursive-descent JSON reader used for JSON objects/arrays and inline YAML flow syntax.
     */
    private static final class JsonReader {
        private final String src;
        private int pos = 0;

        JsonReader(String src) {
            this.src = src;
        }

        Object readValue() {
            skipWhitespace();
            if (pos >= src.length()) {
                return null;
            }
            char c = src.charAt(pos);
            return switch (c) {
                case '{' -> readObject();
                case '[' -> readArray();
                case '"' -> readString();
                case 't', 'f' -> readBoolean();
                case 'n' -> readNull();
                default -> readNumberOrBare();
            };
        }

        private Map<String, Object> readObject() {
            expect('{');
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = readString();
                skipWhitespace();
                expect(':');
                Object value = readValue();
                map.put(key, value);
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                } else {
                    expect('}');
                    break;
                }
            }
            return map;
        }

        private List<Object> readArray() {
            expect('[');
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (true) {
                list.add(readValue());
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                } else {
                    expect(']');
                    break;
                }
            }
            return list;
        }

        private String readString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char c = src.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\' && pos < src.length()) {
                    char esc = src.charAt(pos++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            String hex = src.substring(pos, pos + 4);
                            sb.append((char) Integer.parseInt(hex, 16));
                            pos += 4;
                        }
                        default -> sb.append(esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new LoggingException("Unterminated JSON string");
        }

        private Boolean readBoolean() {
            if (src.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (src.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            throw new LoggingException("Invalid boolean at position " + pos);
        }

        private Object readNull() {
            if (src.startsWith("null", pos)) {
                pos += 4;
                return null;
            }
            throw new LoggingException("Invalid null at position " + pos);
        }

        private Object readNumberOrBare() {
            int start = pos;
            while (pos < src.length()) {
                char c = src.charAt(pos);
                if (c == ',' || c == ']' || c == '}' || Character.isWhitespace(c)) {
                    break;
                }
                pos++;
            }
            String token = src.substring(start, pos);
            try {
                if (token.contains(".") || token.contains("e") || token.contains("E")) {
                    return Double.parseDouble(token);
                }
                return Long.parseLong(token);
            } catch (NumberFormatException ex) {
                return token;
            }
        }

        private void skipWhitespace() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }

        private boolean peek(char expected) {
            return pos < src.length() && src.charAt(pos) == expected;
        }

        private void expect(char expected) {
            if (pos >= src.length() || src.charAt(pos) != expected) {
                throw new LoggingException("Expected '" + expected + "' at position " + pos);
            }
            pos++;
        }
    }
}
