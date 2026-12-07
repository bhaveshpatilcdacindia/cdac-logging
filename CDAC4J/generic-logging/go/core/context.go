package core

import (
	"context"
	"fmt"
	"runtime"
	"strings"
	"sync"
	"time"

	"github.com/cdac/logging/api"
)

type EventHandler interface {
	Handle(event api.LogEvent)
	Close() error
}

type LoggerContext struct {
	mu              sync.RWMutex
	cfg             Config
	levelFilter     *LevelFilter
	filters         []Filter
	processors      []Processor
	handlers        []EventHandler
	contextProvider api.ContextProvider
	loggers         map[string]api.Logger
}

func NewLoggerContext(cfg Config) *LoggerContext {
	lf := NewLevelFilter(cfg)
	return &LoggerContext{
		cfg:             cfg,
		levelFilter:     lf,
		filters:         []Filter{lf},
		contextProvider: api.DefaultContextProvider{},
		loggers:         make(map[string]api.Logger),
	}
}

func (c *LoggerContext) Config() Config {
	c.mu.RLock()
	defer c.mu.RUnlock()
	return c.cfg
}

func (c *LoggerContext) SetContextProvider(cp api.ContextProvider) {
	if cp == nil {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	c.contextProvider = cp
}

func (c *LoggerContext) Reconfigure(cfg Config, handlers []EventHandler, filters []Filter, processors []Processor) {
	c.mu.Lock()
	oldHandlers := c.handlers
	c.cfg = cfg
	c.levelFilter.UpdateConfig(cfg)
	c.filters = []Filter{c.levelFilter}
	for _, f := range filters {
		if f != nil {
			if _, isLevel := f.(*LevelFilter); !isLevel {
				c.filters = append(c.filters, f)
			}
		}
	}
	c.processors = append([]Processor(nil), processors...)
	c.handlers = append([]EventHandler(nil), handlers...)
	c.mu.Unlock()

	for _, h := range oldHandlers {
		_ = h.Close()
	}
}

func (c *LoggerContext) AddHandler(h EventHandler) {
	if h == nil {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	c.handlers = append(c.handlers, h)
}

func (c *LoggerContext) AddProcessor(p Processor) {
	if p == nil {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	c.processors = append(c.processors, p)
}

func (c *LoggerContext) AddFilter(f Filter) {
	if f == nil {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	c.filters = append(c.filters, f)
}

func (c *LoggerContext) GetLogger(name string) api.Logger {
	c.mu.RLock()
	existing, ok := c.loggers[name]
	c.mu.RUnlock()
	if ok {
		return existing
	}

	c.mu.Lock()
	defer c.mu.Unlock()
	if existing, ok := c.loggers[name]; ok {
		return existing
	}
	created := &defaultLogger{name: name, ctx: c}
	c.loggers[name] = created
	return created
}

func (c *LoggerContext) IsEnabled(loggerName string, level api.Level, marker *api.Marker) bool {
	c.mu.RLock()
	filters := append([]Filter(nil), c.filters...)
	c.mu.RUnlock()
	for _, f := range filters {
		if !f.IsEnabled(loggerName, level, marker) {
			return false
		}
	}
	return true
}

func (c *LoggerContext) Dispatch(event api.LogEvent) {
	c.mu.RLock()
	processors := append([]Processor(nil), c.processors...)
	filters := append([]Filter(nil), c.filters...)
	handlers := append([]EventHandler(nil), c.handlers...)
	c.mu.RUnlock()

	current := event
	var keep bool
	for _, p := range processors {
		current, keep = p.Process(current)
		if !keep {
			return
		}
	}
	for _, f := range filters {
		if !f.Accept(current) {
			return
		}
	}
	for _, h := range handlers {
		h.Handle(current)
	}
}

func (c *LoggerContext) Shutdown() {
	c.mu.Lock()
	handlers := c.handlers
	c.handlers = nil
	c.loggers = make(map[string]api.Logger)
	c.mu.Unlock()
	for _, h := range handlers {
		_ = h.Close()
	}
}

type defaultLogger struct {
	name string
	ctx  *LoggerContext
}

func (l *defaultLogger) Name() string                  { return l.name }
func (l *defaultLogger) IsEnabled(lvl api.Level) bool  { return l.ctx.IsEnabled(l.name, lvl, nil) }
func (l *defaultLogger) IsTraceEnabled() bool          { return l.IsEnabled(api.TraceLevel) }
func (l *defaultLogger) IsDebugEnabled() bool          { return l.IsEnabled(api.DebugLevel) }
func (l *defaultLogger) IsInfoEnabled() bool           { return l.IsEnabled(api.InfoLevel) }
func (l *defaultLogger) IsWarnEnabled() bool           { return l.IsEnabled(api.WarnLevel) }
func (l *defaultLogger) IsErrorEnabled() bool          { return l.IsEnabled(api.ErrorLevel) }

func (l *defaultLogger) Trace(msg string, args ...any) { l.Log(context.Background(), api.TraceLevel, msg, args) }
func (l *defaultLogger) Debug(msg string, args ...any) { l.Log(context.Background(), api.DebugLevel, msg, args) }
func (l *defaultLogger) Info(msg string, args ...any)  { l.Log(context.Background(), api.InfoLevel, msg, args) }
func (l *defaultLogger) Warn(msg string, args ...any)  { l.Log(context.Background(), api.WarnLevel, msg, args) }
func (l *defaultLogger) Error(msg string, args ...any) { l.Log(context.Background(), api.ErrorLevel, msg, args) }

func (l *defaultLogger) TraceCtx(ctx context.Context, msg string, args ...any) {
	l.Log(ctx, api.TraceLevel, msg, args)
}
func (l *defaultLogger) DebugCtx(ctx context.Context, msg string, args ...any) {
	l.Log(ctx, api.DebugLevel, msg, args)
}
func (l *defaultLogger) InfoCtx(ctx context.Context, msg string, args ...any) {
	l.Log(ctx, api.InfoLevel, msg, args)
}
func (l *defaultLogger) WarnCtx(ctx context.Context, msg string, args ...any) {
	l.Log(ctx, api.WarnLevel, msg, args)
}
func (l *defaultLogger) ErrorCtx(ctx context.Context, msg string, err error, args ...any) {
	if err != nil {
		l.Log(ctx, api.ErrorLevel, msg, args, api.WithError(err))
		return
	}
	l.Log(ctx, api.ErrorLevel, msg, args)
}

func (l *defaultLogger) Log(ctx context.Context, level api.Level, message string, args []any, opts ...api.LogOption) {
	if level == api.OffLevel {
		return
	}
	var callOpts api.LogCallOptions
	for _, opt := range opts {
		if opt != nil {
			opt(&callOpts)
		}
	}
	if !l.ctx.IsEnabled(l.name, level, callOpts.Marker) {
		return
	}

	l.ctx.mu.RLock()
	cp := l.ctx.contextProvider
	corrKey := l.ctx.cfg.CorrelationKey
	l.ctx.mu.RUnlock()

	ctxMap := cp.GetContext(ctx)
	if corrKey == "" {
		corrKey = DefaultCorrelationKey
	}
	cid := ctxMap[corrKey]

	var errInfo *api.ErrorInfo
	if callOpts.Err != nil {
		errInfo = buildErrorInfo(callOpts.Err)
	}

	event := api.LogEvent{
		Timestamp:     time.Now().UTC(),
		Level:         level,
		LoggerName:    l.name,
		ThreadName:    "goroutine",
		Message:       message,
		Arguments:     append([]any(nil), args...),
		Error:         errInfo,
		Marker:        callOpts.Marker,
		Context:       ctxMap,
		Fields:        callOpts.Fields,
		CorrelationID: cid,
	}
	l.ctx.Dispatch(event)
}

func buildErrorInfo(err error) *api.ErrorInfo {
	buf := make([]byte, 4096)
	n := runtime.Stack(buf, false)
	trace := strings.TrimSpace(string(buf[:n]))
	errType := fmt.Sprintf("%T", err)
	errType = strings.TrimPrefix(errType, "*")
	return &api.ErrorInfo{
		Type:       errType,
		Message:    err.Error(),
		Stacktrace: trace,
	}
}
