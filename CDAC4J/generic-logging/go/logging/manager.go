package logging

import (
	"context"

	"github.com/cdac/logging/api"
	"github.com/cdac/logging/backend"
	"github.com/cdac/logging/core"
)

type Level = api.Level
type Logger = api.Logger
type LogEvent = api.LogEvent
type Marker = api.Marker
type Field = api.Field
type LogOption = api.LogOption
type Config = core.Config

const (
	TraceLevel = api.TraceLevel
	DebugLevel = api.DebugLevel
	InfoLevel  = api.InfoLevel
	WarnLevel  = api.WarnLevel
	ErrorLevel = api.ErrorLevel
	OffLevel   = api.OffLevel
)

var (
	NewMarker        = api.NewMarker
	F                = api.F
	WithMarker       = api.WithMarker
	WithFields       = api.WithFields
	WithField        = api.WithField
	WithError        = api.WithError
	WithContextValue = api.WithContextValue
	WithContextMap   = api.WithContextValues
	WithCorrelation  = api.WithCorrelationID
	ContextFrom      = api.ContextFrom
	DefaultConfig    = core.DefaultConfig
	LoadConfigFile   = core.LoadConfigFile
	LoadYAMLString   = core.LoadYAMLString
)

// Manager is an isolated, concurrency-safe logging runtime instance without global mutable state.
type Manager struct {
	ctx      *core.LoggerContext
	registry *backend.PluginRegistry
}

func NewManager(cfg Config) (*Manager, error) {
	reg := backend.NewDefaultRegistry()
	ctx := core.NewLoggerContext(cfg)
	if err := backend.ConfigureContext(ctx, cfg, reg); err != nil {
		return nil, err
	}
	return &Manager{ctx: ctx, registry: reg}, nil
}

func NewManagerFromDefault(providers ...core.ConfigurationProvider) (*Manager, error) {
	cfg, err := core.LoadConfigDefault(providers...)
	if err != nil {
		return nil, err
	}
	return NewManager(cfg)
}

func (m *Manager) Registry() *backend.PluginRegistry { return m.registry }
func (m *Manager) Context() *core.LoggerContext     { return m.ctx }

func (m *Manager) GetLogger(name string) Logger {
	return m.ctx.GetLogger(name)
}

func (m *Manager) Reconfigure(cfg Config) error {
	return backend.ConfigureContext(m.ctx, cfg, m.registry)
}

func (m *Manager) Shutdown() {
	m.ctx.Shutdown()
}

func (m *Manager) SlogHandler(loggerName string) *SlogBridge {
	return NewSlogBridge(m, loggerName)
}

// Helper for context-aware structured logging without verbose option slices.
func InfoWithFields(ctx context.Context, logger Logger, msg string, fields map[string]any, args ...any) {
	logger.Log(ctx, InfoLevel, msg, args, WithFields(fields))
}
