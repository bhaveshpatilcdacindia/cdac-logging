package core

import (
	"encoding/json"
	"fmt"
	"strconv"
	"strings"
)

type yamlLine struct {
	num    int
	indent int
	text   string
}

// ParseYAMLObject parses the canonical logging configuration YAML subset (and JSON).
func ParseYAMLObject(content string) (map[string]any, error) {
	trimmed := strings.TrimSpace(content)
	if trimmed == "" {
		return map[string]any{}, nil
	}
	if strings.HasPrefix(trimmed, "{") {
		var out map[string]any
		if err := json.Unmarshal([]byte(trimmed), &out); err != nil {
			return nil, err
		}
		return out, nil
	}

	lines := tokenizeLines(content)
	if len(lines) == 0 {
		return map[string]any{}, nil
	}
	pos := 0
	val, err := parseBlock(lines, &pos, lines[0].indent)
	if err != nil {
		return nil, err
	}
	m, ok := val.(map[string]any)
	if !ok {
		return nil, fmt.Errorf("expected root YAML mapping")
	}
	return m, nil
}

func parseBlock(lines []yamlLine, pos *int, expectedIndent int) (any, error) {
	if *pos >= len(lines) {
		return map[string]any{}, nil
	}
	first := lines[*pos]
	if strings.HasPrefix(first.text, "- ") || first.text == "-" {
		return parseList(lines, pos, expectedIndent)
	}
	return parseMap(lines, pos, expectedIndent)
}

func parseMap(lines []yamlLine, pos *int, baseIndent int) (map[string]any, error) {
	out := make(map[string]any)
	for *pos < len(lines) {
		line := lines[*pos]
		if line.indent < baseIndent || strings.HasPrefix(line.text, "- ") || line.text == "-" {
			break
		}
		if line.indent > baseIndent {
			return nil, fmt.Errorf("unexpected indentation on line %d: %s", line.num, line.text)
		}
		*pos++
		colon := findUnquotedColon(line.text)
		if colon <= 0 {
			return nil, fmt.Errorf("invalid YAML key/value on line %d: %s", line.num, line.text)
		}
		key := unquote(strings.TrimSpace(line.text[:colon]))
		rest := strings.TrimSpace(line.text[colon+1:])
		if rest != "" {
			v, err := parseInlineValue(rest)
			if err != nil {
				return nil, err
			}
			out[key] = v
		} else if *pos < len(lines) && lines[*pos].indent > baseIndent {
			v, err := parseBlock(lines, pos, lines[*pos].indent)
			if err != nil {
				return nil, err
			}
			out[key] = v
		} else if *pos < len(lines) && lines[*pos].indent == baseIndent &&
			(strings.HasPrefix(lines[*pos].text, "- ") || lines[*pos].text == "-") {
			v, err := parseList(lines, pos, baseIndent)
			if err != nil {
				return nil, err
			}
			out[key] = v
		} else {
			out[key] = map[string]any{}
		}
	}
	return out, nil
}

func parseList(lines []yamlLine, pos *int, baseIndent int) ([]any, error) {
	var out []any
	for *pos < len(lines) {
		line := lines[*pos]
		if line.indent < baseIndent || (!strings.HasPrefix(line.text, "- ") && line.text != "-") {
			break
		}
		if line.indent > baseIndent {
			break
		}
		*pos++
		afterDash := ""
		if len(line.text) > 1 {
			afterDash = strings.TrimSpace(line.text[2:])
		}
		if afterDash == "" {
			if *pos < len(lines) && lines[*pos].indent > baseIndent {
				v, err := parseBlock(lines, pos, lines[*pos].indent)
				if err != nil {
					return nil, err
				}
				out = append(out, v)
			} else {
				out = append(out, nil)
			}
			continue
		}
		colon := findUnquotedColon(afterDash)
		if colon > 0 {
			item := make(map[string]any)
			key := unquote(strings.TrimSpace(afterDash[:colon]))
			valStr := strings.TrimSpace(afterDash[colon+1:])
			itemIndent := line.indent + 2
			if valStr != "" {
				v, err := parseInlineValue(valStr)
				if err != nil {
					return nil, err
				}
				item[key] = v
			} else if *pos < len(lines) && lines[*pos].indent > itemIndent {
				v, err := parseBlock(lines, pos, lines[*pos].indent)
				if err != nil {
					return nil, err
				}
				item[key] = v
			} else {
				item[key] = map[string]any{}
			}
			if *pos < len(lines) && lines[*pos].indent >= itemIndent && !strings.HasPrefix(lines[*pos].text, "- ") {
				rest, err := parseMap(lines, pos, lines[*pos].indent)
				if err != nil {
					return nil, err
				}
				for rk, rv := range rest {
					item[rk] = rv
				}
			}
			out = append(out, item)
		} else {
			v, err := parseInlineValue(afterDash)
			if err != nil {
				return nil, err
			}
			out = append(out, v)
		}
	}
	return out, nil
}

func parseInlineValue(raw string) (any, error) {
	if strings.HasPrefix(raw, "[") || strings.HasPrefix(raw, "{") {
		var out any
		if err := json.Unmarshal([]byte(raw), &out); err != nil {
			return nil, err
		}
		return out, nil
	}
	if (strings.HasPrefix(raw, `"`) && strings.HasSuffix(raw, `"`) && len(raw) >= 2) ||
		(strings.HasPrefix(raw, `'`) && strings.HasSuffix(raw, `'`) && len(raw) >= 2) {
		return unquote(raw), nil
	}
	switch strings.ToLower(raw) {
	case "null", "~":
		return nil, nil
	case "true":
		return true, nil
	case "false":
		return false, nil
	}
	if strings.Contains(raw, ".") {
		if f, err := strconv.ParseFloat(raw, 64); err == nil {
			return f, nil
		}
	}
	if i, err := strconv.ParseInt(raw, 10, 64); err == nil {
		return i, nil
	}
	return raw, nil
}

func findUnquotedColon(line string) int {
	inSingle := false
	inDouble := false
	for i := 0; i < len(line); i++ {
		c := line[i]
		if c == '\'' && !inDouble {
			inSingle = !inSingle
		} else if c == '"' && !inSingle && (i == 0 || line[i-1] != '\\') {
			inDouble = !inDouble
		} else if c == ':' && !inSingle && !inDouble {
			if i+1 == len(line) || line[i+1] == ' ' || line[i+1] == '\t' {
				return i
			}
		}
	}
	return -1
}

func unquote(s string) string {
	if len(s) >= 2 && s[0] == '"' && s[len(s)-1] == '"' {
		inner := s[1 : len(s)-1]
		inner = strings.ReplaceAll(inner, `\"`, `"`)
		inner = strings.ReplaceAll(inner, `\\`, `\`)
		inner = strings.ReplaceAll(inner, `\n`, "\n")
		inner = strings.ReplaceAll(inner, `\t`, "\t")
		return inner
	}
	if len(s) >= 2 && s[0] == '\'' && s[len(s)-1] == '\'' {
		return strings.ReplaceAll(s[1:len(s)-1], "''", "'")
	}
	return s
}

func tokenizeLines(content string) []yamlLine {
	rawLines := strings.Split(strings.ReplaceAll(content, "\r\n", "\n"), "\n")
	var out []yamlLine
	for idx, raw := range rawLines {
		stripped := stripComment(raw)
		if strings.TrimSpace(stripped) == "" {
			continue
		}
		indent := 0
		for indent < len(stripped) && stripped[indent] == ' ' {
			indent++
		}
		text := strings.TrimSpace(stripped[indent:])
		if text == "---" || text == "..." {
			continue
		}
		out = append(out, yamlLine{num: idx + 1, indent: indent, text: text})
	}
	return out
}

func stripComment(line string) string {
	inSingle := false
	inDouble := false
	for i := 0; i < len(line); i++ {
		c := line[i]
		if c == '\'' && !inDouble {
			inSingle = !inSingle
		} else if c == '"' && !inSingle && (i == 0 || line[i-1] != '\\') {
			inDouble = !inDouble
		} else if c == '#' && !inSingle && !inDouble && (i == 0 || line[i-1] == ' ' || line[i-1] == '\t') {
			return line[:i]
		}
	}
	return line
}
