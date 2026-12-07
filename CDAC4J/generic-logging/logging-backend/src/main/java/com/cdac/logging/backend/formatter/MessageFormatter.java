package com.cdac.logging.backend.formatter;

import java.util.Arrays;

/**
 * Formats parameterized message templates using {@code {}} placeholders.
 */
public final class MessageFormatter {

    private MessageFormatter() {
    }

    /**
     * Replaces unescaped {@code {}} placeholders in {@code template} with string representations
     * of {@code arguments}. Escaped {@code \{}} renders literally as {@code {}}.
     */
    public static String format(String template, Object[] arguments) {
        if (template == null) {
            return "null";
        }
        if (arguments == null || arguments.length == 0 || !template.contains("{}")) {
            return template;
        }

        StringBuilder out = new StringBuilder(template.length() + arguments.length * 16);
        int argIndex = 0;
        int cursor = 0;
        int len = template.length();

        while (cursor < len) {
            int placeholder = template.indexOf("{}", cursor);
            if (placeholder == -1 || argIndex >= arguments.length) {
                out.append(template, cursor, len);
                break;
            }

            if (placeholder > 0 && template.charAt(placeholder - 1) == '\\') {
                if (placeholder > 1 && template.charAt(placeholder - 2) == '\\') {
                    // Escaped backslash before placeholder: '\\{}' -> '\' + formatted arg.
                    out.append(template, cursor, placeholder - 1);
                    appendArgument(out, arguments[argIndex++]);
                } else {
                    // Escaped placeholder: '\{}' -> '{}'.
                    out.append(template, cursor, placeholder - 1);
                    out.append("{}");
                }
            } else {
                out.append(template, cursor, placeholder);
                appendArgument(out, arguments[argIndex++]);
            }
            cursor = placeholder + 2;
        }
        return out.toString();
    }

    private static void appendArgument(StringBuilder out, Object arg) {
        if (arg == null) {
            out.append("null");
            return;
        }
        if (!arg.getClass().isArray()) {
            out.append(arg);
            return;
        }
        if (arg instanceof Object[] arr) {
            out.append(Arrays.deepToString(arr));
        } else if (arg instanceof int[] arr) {
            out.append(Arrays.toString(arr));
        } else if (arg instanceof long[] arr) {
            out.append(Arrays.toString(arr));
        } else if (arg instanceof double[] arr) {
            out.append(Arrays.toString(arr));
        } else if (arg instanceof boolean[] arr) {
            out.append(Arrays.toString(arr));
        } else if (arg instanceof byte[] arr) {
            out.append(Arrays.toString(arr));
        } else if (arg instanceof short[] arr) {
            out.append(Arrays.toString(arr));
        } else if (arg instanceof float[] arr) {
            out.append(Arrays.toString(arr));
        } else if (arg instanceof char[] arr) {
            out.append(Arrays.toString(arr));
        }
    }
}
