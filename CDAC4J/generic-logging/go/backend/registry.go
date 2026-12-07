package backend

import (
	"fmt"
	"os"
	"strings"
	"sync"

	"github.com/cdac/logging/api"
	"github.com/cdac/logging/core"
)

type AppenderFactory func(cfg core.AppenderConfig, layout Layout) (Appender, error)
type LayoutFactory func(cfg core.AppenderConfig) (Layout, error)
type FilterFactory func(cfg core.FilterConfig, rootCfg core.Config) (core.Filter, error)
type ProcessorFactory func(cfg core.ProcessorConfig, rootCfg core.Config) (core.Processor, error)

// PluginRegistry holds instance-scoped plugin factories (no mandatory global mutable state).
type PluginRegistry struct {
	mu         sync.RWMutex
	appenders  map[string]AppenderFactory
	layouts    map[string]LayoutFactory
	filters    map[string]FilterFactory
	processors map[string]ProcessorFactory
}

func NewDefaultRegistry() *PluginRegistry {
	r := &PluginRegistry{
		appenders:  make(map[string]AppenderFactory),
		layouts:    make(map[string]LayoutFactory),
		filters:    make(map[string]FilterFactory),
		processors: make(map[string]ProcessorFactory),
	}

	r.RegisterLayout("pattern", func(cfg core.AppenderConfig) (Layout, error) {
		return NewPatternLayout(cfg.Pattern), nil
	})
	r.RegisterLayout("json", func(_ core.AppenderConfig) (Layout, error) {
		return NewJsonLayout(), nil
	})

	r.RegisterAppender("console", func(cfg core.AppenderConfig, layout Layout) (Appender, error) {
		return NewConsoleAppender(cfg.Name, layout, os.Stdout), nil
	})
	r.RegisterAppender("file", func(cfg core.AppenderConfig, layout Layout) (Appender, error) {
		return NewFileAppender(cfg.Name, cfg.FilePath, layout, cfg.Append), nil
	})
	r.RegisterAppender("rolling-file", func(cfg core.AppenderConfig, layout Layout) (Appender, error) {
		rp, err := RollingPolicyFromConfig(cfg.RollingPolicy)
		if err != nil {
			return nil, err
		}
		return NewRollingFileAppender(cfg.Name, cfg.FilePath, layout, rp, cfg.Append), nil
	})

	r.RegisterFilter("level", func(_ core.FilterConfig, rootCfg core.Config) (core.Filter, error) {
		return core.NewLevelFilter(rootCfg), nil
	})
	r.RegisterFilter("marker", func(cfg core.FilterConfig, _ core.Config) (core.Filter, error) {
		mode := fmt.Sprint(cfg.Options["mode"])
		if mode == "" || mode == "<nil>" {
			mode = "ALLOW"
		}
		return &core.MarkerFilter{
			MarkerName: fmt.Sprint(cfg.Options["marker"]),
			Mode:       mode,
		}, nil
	})
	r.RegisterFilter("field", func(cfg core.FilterConfig, _ core.Config) (core.Filter, error) {
		mode := fmt.Sprint(cfg.Options["mode"])
		if mode == "" || mode == "<nil>" {
			mode = "ALLOW"
		}
		eq, hasEq := cfg.Options["equals"]
		return &core.FieldFilter{
			Key:           fmt.Sprint(cfg.Options["field"]),
			ExpectedValue: fmt.Sprint(eq),
			HasExpected:   hasEq && eq != nil,
			Mode:          mode,
		}, nil
	})

	r.RegisterProcessor("correlation", func(_ core.ProcessorConfig, rootCfg core.Config) (core.Processor, error) {
		return &core.CorrelationProcessor{CorrelationKey: rootCfg.CorrelationKey}, nil
	})
	r.RegisterProcessor("redact", func(cfg core.ProcessorConfig, _ core.Config) (core.Processor, error) {
		var keys []string
		if rawList, ok := cfg.Options["redactKeys"].([]any); ok {
			for _, item := range rawList {
				keys = append(keys, fmt.Sprint(item))
			}
		}
		mask := fmt.Sprint(cfg.Options["mask"])
		if mask == "" || mask == "<nil>" {
			mask = "***"
		}
		return core.NewRedactProcessor(keys, mask), nil
	})

	return r
}

func (r *PluginRegistry) RegisterAppender(t string, f AppenderFactory) {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.appenders[strings.ToLower(strings.TrimSpace(t))] = f
}

func (r *PluginRegistry) RegisterLayout(t string, f LayoutFactory) {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.layouts[strings.ToLower(strings.TrimSpace(t))] = f
}

func (r *PluginRegistry) RegisterFilter(t string, f FilterFactory) {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.filters[strings.ToLower(strings.TrimSpace(t))] = f
}

func (r *PluginRegistry) RegisterProcessor(t string, f ProcessorFactory) {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.processors[strings.ToLower(strings.TrimSpace(t))] = f
}

func (r *PluginRegistry) CreateLayout(cfg core.AppenderConfig) (Layout, error) {
	r.mu.RLock()
	f, ok := r.layouts[strings.ToLower(strings.TrimSpace(cfg.Layout))]
	r.mu.RUnlock()
	if !ok {
		return nil, fmt.Errorf("unsupported logging layout: %s", cfg.Layout)
	}
	return f(cfg)
}

func (r *PluginRegistry) CreateAppender(cfg core.AppenderConfig, layout Layout) (Appender, error) {
	r.mu.RLock()
	f, ok := r.appenders[strings.ToLower(strings.TrimSpace(cfg.Type))]
	r.mu.RUnlock()
	if !ok {
		return nil, fmt.Errorf("unsupported logging appender: %s", cfg.Type)
	}
	return f(cfg, layout)
}

func (r *PluginRegistry) CreateFilter(cfg core.FilterConfig, rootCfg core.Config) (core.Filter, error) {
	r.mu.RLock()
	f, ok := r.filters[strings.ToLower(strings.TrimSpace(cfg.Type))]
	r.mu.RUnlock()
	if !ok {
		return nil, fmt.Errorf("unsupported logging filter: %s", cfg.Type)
	}
	return f(cfg, rootCfg)
}

func (r *PluginRegistry) CreateProcessor(cfg core.ProcessorConfig, rootCfg core.Config) (core.Processor, error) {
	r.mu.RLock()
	f, ok := r.processors[strings.ToLower(strings.TrimSpace(cfg.Type))]
	r.mu.RUnlock()
	if !ok {
		return nil, fmt.Errorf("unsupported logging processor: %s", cfg.Type)
	}
	return f(cfg, rootCfg)
}

type AppenderBinding struct {
	Appender  Appender
	Threshold *api.Level
}

type Handler struct {
	mu       sync.RWMutex
	bindings []AppenderBinding
}

func NewHandler(bindings []AppenderBinding) (*Handler, error) {
	for _, b := range bindings {
		if !b.Appender.IsStarted() {
			if err := b.Appender.Start(); err != nil {
				return nil, err
			}
		}
	}
	return &Handler{bindings: append([]AppenderBinding(nil), bindings...)}, nil
}

func (h *Handler) Handle(event api.LogEvent) {
	h.mu.RLock()
	bindings := append([]AppenderBinding(nil), h.bindings...)
	h.mu.RUnlock()
	for _, b := range bindings {
		if b.Threshold == nil || event.Level.IsEnabledFor(*b.Threshold) {
			b.Appender.Append(event)
		}
	}
}

func (h *Handler) Close() error {
	h.mu.Lock()
	bindings := h.bindings
	h.bindings = nil
	h.mu.Unlock()
	for _, b := range bindings {
		_ = b.Appender.Stop()
	}
	return nil
}

func ConfigureContext(ctx *core.LoggerContext, cfg core.Config, registry *PluginRegistry) error {
	if registry == nil {
		registry = NewDefaultRegistry()
	}
	var bindings []AppenderBinding
	for _, ac := range cfg.Appenders {
		if !ac.Enabled {
			continue
		}
		layout, err := registry.CreateLayout(ac)
		if err != nil {
			return err
		}
		appender, err := registry.CreateAppender(ac, layout)
		if err != nil {
			return err
		}
		bindings = append(bindings, AppenderBinding{Appender: appender, Threshold: ac.Level})
	}
	if len(bindings) == 0 {
		bindings = append(bindings, AppenderBinding{
			Appender: NewConsoleAppender("console", NewPatternLayout(cfg.Pattern), os.Stdout),
		})
	}

	var filters []core.Filter
	for _, fc := range cfg.Filters {
		f, err := registry.CreateFilter(fc, cfg)
		if err != nil {
			return err
		}
		filters = append(filters, f)
	}
	var processors []core.Processor
	for _, pc := range cfg.Processors {
		p, err := registry.CreateProcessor(pc, cfg)
		if err != nil {
			return err
		}
		processors = append(processors, p)
	}
	handler, err := NewHandler(bindings)
	if err != nil {
		return err
	}
	ctx.Reconfigure(cfg, []core.EventHandler{handler}, filters, processors)
	return nil
}
