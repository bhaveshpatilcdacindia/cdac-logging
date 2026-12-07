package api

import (
	"context"
	"time"
)

// ErrorInfo represents normalized exception/error details matching spec/log-event-schema.json.
type ErrorInfo struct {
	Type       string
	Message    string
	Stacktrace string
}

// Field represents a structured key-value attribute.
type Field struct {
	Key   string
	Value any
}

func F(key string, value any) Field {
	return Field{Key: key, Value: value}
}

// LogEvent is the immutable event record passed through processors, filters, and appenders.
type LogEvent struct {
	Timestamp     time.Time
	Level         Level
	LoggerName    string
	ThreadName    string
	Message       string
	Arguments     []any
	Error         *ErrorInfo
	Marker        *Marker
	Context       map[string]string
	Fields        map[string]any
	CorrelationID string
}

// LogOption configures optional structured metadata on a Log call.
type LogOption func(*LogCallOptions)

type LogCallOptions struct {
	Marker *Marker
	Fields map[string]any
	Err    error
}

func WithMarker(m *Marker) LogOption {
	return func(o *LogCallOptions) {
		o.Marker = m
	}
}

func WithFields(fields map[string]any) LogOption {
	return func(o *LogCallOptions) {
		if len(fields) == 0 {
			return
		}
		if o.Fields == nil {
			o.Fields = make(map[string]any, len(fields))
		}
		for k, v := range fields {
			if k != "" {
				o.Fields[k] = v
			}
		}
	}
}

func WithField(key string, val any) LogOption {
	return func(o *LogCallOptions) {
		if key == "" {
			return
		}
		if o.Fields == nil {
			o.Fields = make(map[string]any)
		}
		o.Fields[key] = val
	}
}

func WithError(err error) LogOption {
	return func(o *LogCallOptions) {
		o.Err = err
	}
}

// ContextProvider extracts contextual key-value pairs from a Go context.Context.
type ContextProvider interface {
	GetContext(ctx context.Context) map[string]string
}

type DefaultContextProvider struct{}

func (DefaultContextProvider) GetContext(ctx context.Context) map[string]string {
	return ContextFrom(ctx)
}

// Logger is the primary public logging contract in Go.
type Logger interface {
	Name() string
	IsEnabled(level Level) bool
	IsTraceEnabled() bool
	IsDebugEnabled() bool
	IsInfoEnabled() bool
	IsWarnEnabled() bool
	IsErrorEnabled() bool

	Trace(message string, args ...any)
	Debug(message string, args ...any)
	Info(message string, args ...any)
	Warn(message string, args ...any)
	Error(message string, args ...any)

	TraceCtx(ctx context.Context, message string, args ...any)
	DebugCtx(ctx context.Context, message string, args ...any)
	InfoCtx(ctx context.Context, message string, args ...any)
	WarnCtx(ctx context.Context, message string, args ...any)
	ErrorCtx(ctx context.Context, message string, err error, args ...any)

	Log(ctx context.Context, level Level, message string, args []any, opts ...LogOption)
}
