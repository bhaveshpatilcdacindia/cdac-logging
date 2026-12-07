package backend

import (
	"fmt"
	"strings"
)

// FormatMessage formats {} placeholders with \{} and \\{} escaping matching Java/Python.
func FormatMessage(template string, args []any) string {
	if len(args) == 0 || !strings.Contains(template, "{}") {
		return template
	}
	var out strings.Builder
	out.Grow(len(template) + len(args)*16)

	argIdx := 0
	cursor := 0
	n := len(template)

	for cursor < n {
		rel := strings.Index(template[cursor:], "{}")
		if rel == -1 || argIdx >= len(args) {
			out.WriteString(template[cursor:])
			break
		}
		ph := cursor + rel
		if ph > 0 && template[ph-1] == '\\' {
			if ph > 1 && template[ph-2] == '\\' {
				out.WriteString(template[cursor : ph-1])
				out.WriteString(formatArg(args[argIdx]))
				argIdx++
			} else {
				out.WriteString(template[cursor : ph-1])
				out.WriteString("{}")
			}
		} else {
			out.WriteString(template[cursor:ph])
			out.WriteString(formatArg(args[argIdx]))
			argIdx++
		}
		cursor = ph + 2
	}
	return out.String()
}

func formatArg(arg any) string {
	if arg == nil {
		return "null"
	}
	return fmt.Sprint(arg)
}
