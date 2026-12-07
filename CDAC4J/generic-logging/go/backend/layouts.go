package backend

import (
	"encoding/json"
	"fmt"
	"sort"
	"strings"
	"time"

	"github.com/cdac/logging/api"
)

const (
	defaultPattern    = "%d{yyyy-MM-dd HH:mm:ss} [%level] [%thread] %logger - %msg%n"
	defaultDateFormat = "yyyy-MM-dd HH:mm:ss"
)

type Layout interface {
	ContentType() string
	Format(event api.LogEvent) string
}

type tokenWriter func(event api.LogEvent, out *strings.Builder)

type PatternLayout struct {
	pattern           string
	tokens            []tokenWriter
	suppressThrowable bool
}

func NewPatternLayout(pattern string) *PatternLayout {
	if pattern == "" {
		pattern = defaultPattern
	}
	return &PatternLayout{
		pattern:           pattern,
		suppressThrowable: strings.Contains(pattern, "%nopex"),
		tokens:            compilePattern(pattern),
	}
}

func (p *PatternLayout) ContentType() string { return "text/plain" }
func (p *PatternLayout) Pattern() string     { return p.pattern }

func (p *PatternLayout) Format(event api.LogEvent) string {
	var out strings.Builder
	out.Grow(128)
	for _, tok := range p.tokens {
		tok(event, &out)
	}
	if !p.suppressThrowable && event.Error != nil && event.Error.Stacktrace != "" {
		s := out.String()
		if len(s) > 0 && s[len(s)-1] != '\n' {
			out.WriteByte('\n')
		}
		out.WriteString(event.Error.Stacktrace)
		out.WriteByte('\n')
	}
	return out.String()
}

func compilePattern(pattern string) []tokenWriter {
	var tokens []tokenWriter
	var lit strings.Builder
	i := 0
	n := len(pattern)

	for i < n {
		if pattern[i] != '%' {
			lit.WriteByte(pattern[i])
			i++
			continue
		}
		if i+1 < n && pattern[i+1] == '%' {
			lit.WriteByte('%')
			i += 2
			continue
		}
		if lit.Len() > 0 {
			text := lit.String()
			tokens = append(tokens, func(_ api.LogEvent, out *strings.Builder) { out.WriteString(text) })
			lit.Reset()
		}
		start := i + 1
		end := start
		for end < n && ((pattern[end] >= 'a' && pattern[end] <= 'z') || (pattern[end] >= 'A' && pattern[end] <= 'Z')) {
			end++
		}
		name := pattern[start:end]
		var option string
		hasOpt := false
		if end < n && pattern[end] == '{' {
			closeIdx := strings.IndexByte(pattern[end+1:], '}')
			if closeIdx >= 0 {
				option = pattern[end+1 : end+1+closeIdx]
				hasOpt = true
				i = end + 1 + closeIdx + 1
			} else {
				i = end
			}
		} else {
			i = end
		}
		tokens = append(tokens, buildTokenWriter(name, option, hasOpt))
	}
	if lit.Len() > 0 {
		text := lit.String()
		tokens = append(tokens, func(_ api.LogEvent, out *strings.Builder) { out.WriteString(text) })
	}
	return tokens
}

func buildTokenWriter(name, option string, hasOpt bool) tokenWriter {
	switch name {
	case "d", "date":
		fmtStr := option
		if fmtStr == "" {
			fmtStr = defaultDateFormat
		}
		goLayout := translateCanonicalDate(fmtStr)
		return func(e api.LogEvent, out *strings.Builder) {
			out.WriteString(e.Timestamp.Local().Format(goLayout))
		}
	case "level", "p":
		return func(e api.LogEvent, out *strings.Builder) { out.WriteString(e.Level.String()) }
	case "thread", "t":
		return func(e api.LogEvent, out *strings.Builder) { out.WriteString(e.ThreadName) }
	case "logger", "c":
		return func(e api.LogEvent, out *strings.Builder) { out.WriteString(e.LoggerName) }
	case "msg", "m":
		return func(e api.LogEvent, out *strings.Builder) {
			out.WriteString(FormatMessage(e.Message, e.Arguments))
		}
	case "marker":
		return func(e api.LogEvent, out *strings.Builder) {
			if e.Marker != nil {
				out.WriteString(e.Marker.Name())
			}
		}
	case "correlationId":
		return func(e api.LogEvent, out *strings.Builder) {
			out.WriteString(e.CorrelationID)
		}
	case "fields":
		return func(e api.LogEvent, out *strings.Builder) {
			if len(e.Fields) > 0 {
				out.WriteString(formatSortedAnyMap(e.Fields))
			}
		}
	case "mdc", "X":
		if !hasOpt || option == "" {
			return func(e api.LogEvent, out *strings.Builder) {
				if len(e.Context) > 0 {
					out.WriteString(formatSortedStringMap(e.Context))
				}
			}
		}
		return func(e api.LogEvent, out *strings.Builder) {
			if val, ok := e.Context[option]; ok {
				out.WriteString(val)
			}
		}
	case "n":
		return func(_ api.LogEvent, out *strings.Builder) { out.WriteByte('\n') }
	case "nopex":
		return func(_ api.LogEvent, _ *strings.Builder) {}
	default:
		raw := "%" + name
		if hasOpt {
			raw += "{" + option + "}"
		}
		return func(_ api.LogEvent, out *strings.Builder) { out.WriteString(raw) }
	}
}

func translateCanonicalDate(canonical string) string {
	r := strings.NewReplacer(
		"'T'", "T",
		"yyyy", "2006",
		"MM", "01",
		"dd", "02",
		"HH", "15",
		"mm", "04",
		"ss", "05",
		".SSS", ".000",
		"SSS", "000",
		"XXX", "Z07:00",
		"Z", "Z0700",
	)
	return r.Replace(canonical)
}

func formatSortedStringMap(m map[string]string) string {
	keys := make([]string, 0, len(m))
	for k := range m {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	var sb strings.Builder
	sb.WriteByte('{')
	for i, k := range keys {
		if i > 0 {
			sb.WriteString(", ")
		}
		sb.WriteString(k)
		sb.WriteByte('=')
		sb.WriteString(m[k])
	}
	sb.WriteByte('}')
	return sb.String()
}

func formatSortedAnyMap(m map[string]any) string {
	keys := make([]string, 0, len(m))
	for k := range m {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	var sb strings.Builder
	sb.WriteByte('{')
	for i, k := range keys {
		if i > 0 {
			sb.WriteString(", ")
		}
		sb.WriteString(k)
		sb.WriteByte('=')
		sb.WriteString(fmt.Sprint(m[k]))
	}
	sb.WriteByte('}')
	return sb.String()
}

type jsonErrorPayload struct {
	Type       string `json:"type"`
	Message    string `json:"message"`
	Stacktrace string `json:"stacktrace,omitempty"`
}

type jsonRuntimePayload struct {
	Language string `json:"language"`
	Thread   string `json:"thread"`
}

type jsonEventPayload struct {
	SchemaVersion string             `json:"schemaVersion"`
	Timestamp     string             `json:"timestamp"`
	Level         string             `json:"level"`
	Logger        string             `json:"logger"`
	Message       string             `json:"message"`
	Template      string             `json:"template,omitempty"`
	CorrelationID string             `json:"correlationId,omitempty"`
	Marker        string             `json:"marker,omitempty"`
	Context       map[string]string  `json:"context,omitempty"`
	Fields        map[string]any     `json:"fields,omitempty"`
	Error         *jsonErrorPayload  `json:"error,omitempty"`
	Runtime       jsonRuntimePayload `json:"runtime"`
}

// JsonLayout serializes LogEvent instances to canonical NDJSON matching spec/log-event-schema.json.
type JsonLayout struct{}

func NewJsonLayout() *JsonLayout { return &JsonLayout{} }

func (j *JsonLayout) ContentType() string { return "application/x-ndjson" }

func (j *JsonLayout) Format(event api.LogEvent) string {
	payload := jsonEventPayload{
		SchemaVersion: "1.0",
		Timestamp:     event.Timestamp.UTC().Format(time.RFC3339Nano),
		Level:         event.Level.String(),
		Logger:        event.LoggerName,
		Message:       FormatMessage(event.Message, event.Arguments),
		CorrelationID: event.CorrelationID,
		Runtime: jsonRuntimePayload{
			Language: "go",
			Thread:   event.ThreadName,
		},
	}
	if len(event.Arguments) > 0 {
		payload.Template = event.Message
	}
	if event.Marker != nil {
		payload.Marker = event.Marker.Name()
	}
	if len(event.Context) > 0 {
		payload.Context = event.Context
	}
	if len(event.Fields) > 0 {
		payload.Fields = event.Fields
	}
	if event.Error != nil {
		payload.Error = &jsonErrorPayload{
			Type:       event.Error.Type,
			Message:    event.Error.Message,
			Stacktrace: event.Error.Stacktrace,
		}
	}
	b, _ := json.Marshal(payload)
	return string(b) + "\n"
}
