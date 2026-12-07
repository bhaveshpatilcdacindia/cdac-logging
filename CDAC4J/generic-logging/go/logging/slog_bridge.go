package logging

import (
	"context"
	"log/slog"

	"github.com/cdac/logging/api"
)

// SlogBridge adapts Go 1.21+ log/slog records into CDAC logging.
type SlogBridge struct {
	manager    *Manager
	loggerName string
	attrs      []slog.Attr
}

func NewSlogBridge(manager *Manager, loggerName string) *SlogBridge {
	if loggerName == "" {
		loggerName = "slog"
	}
	return &SlogBridge{manager: manager, loggerName: loggerName}
}

func (s *SlogBridge) Enabled(_ context.Context, lvl slog.Level) bool {
	return s.manager.GetLogger(s.loggerName).IsEnabled(mapSlogLevel(lvl))
}

func (s *SlogBridge) Handle(ctx context.Context, rec slog.Record) error {
	mapped := mapSlogLevel(rec.Level)
	fields := make(map[string]any)
	for _, a := range s.attrs {
		fields[a.Key] = a.Value.Any()
	}
	rec.Attrs(func(a slog.Attr) bool {
		fields[a.Key] = a.Value.Any()
		return true
	})
	var opts []api.LogOption
	if len(fields) > 0 {
		opts = append(opts, api.WithFields(fields))
	}
	s.manager.GetLogger(s.loggerName).Log(ctx, mapped, rec.Message, nil, opts...)
	return nil
}

func (s *SlogBridge) WithAttrs(attrs []slog.Attr) slog.Handler {
	merged := append([]slog.Attr(nil), s.attrs...)
	merged = append(merged, attrs...)
	return &SlogBridge{manager: s.manager, loggerName: s.loggerName, attrs: merged}
}

func (s *SlogBridge) WithGroup(name string) slog.Handler {
	if name == "" {
		return s
	}
	return &SlogBridge{manager: s.manager, loggerName: s.loggerName + "." + name, attrs: s.attrs}
}

func mapSlogLevel(lvl slog.Level) api.Level {
	switch {
	case lvl < slog.LevelDebug:
		return api.TraceLevel
	case lvl < slog.LevelInfo:
		return api.DebugLevel
	case lvl < slog.LevelWarn:
		return api.InfoLevel
	case lvl < slog.LevelError:
		return api.WarnLevel
	default:
		return api.ErrorLevel
	}
}
