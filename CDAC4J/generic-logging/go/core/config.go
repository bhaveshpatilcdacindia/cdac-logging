package core

import (
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"

	"github.com/cdac/logging/api"
)

const (
	DefaultPattern        = "%d{yyyy-MM-dd HH:mm:ss} [%level] [%thread] %logger - %msg%n"
	DefaultFilePath       = "logs/application.log"
	DefaultCorrelationKey = "correlationId"
)

type RollingPolicyConfig struct {
	MaxFileSize     string
	MaxHistory      int
	FileNamePattern string
	RollOnDate      bool
}

type AppenderConfig struct {
	Name          string
	Type          string
	Enabled       bool
	Level         *api.Level
	Layout        string
	Pattern       string
	FilePath      string
	Append        bool
	RollingPolicy RollingPolicyConfig
}

type FilterConfig struct {
	Type    string
	Options map[string]any
}

type ProcessorConfig struct {
	Type    string
	Options map[string]any
}

type Config struct {
	RootLevel      api.Level
	CorrelationKey string
	LoggerLevels   map[string]api.Level
	Appenders      []AppenderConfig
	Filters        []FilterConfig
	Processors     []ProcessorConfig
	Pattern        string
	FilePath       string
}

func DefaultConfig() Config {
	return Config{
		RootLevel:      api.InfoLevel,
		CorrelationKey: DefaultCorrelationKey,
		LoggerLevels:   map[string]api.Level{},
		Appenders: []AppenderConfig{
			{
				Name:     "console",
				Type:     "console",
				Enabled:  true,
				Layout:   "pattern",
				Pattern:  DefaultPattern,
				FilePath: DefaultFilePath,
				Append:   true,
			},
		},
		Pattern:  DefaultPattern,
		FilePath: DefaultFilePath,
	}
}

func (c Config) ResolveLevel(loggerName string) api.Level {
	if loggerName == "" || len(c.LoggerLevels) == 0 {
		return c.RootLevel
	}
	if lvl, ok := c.LoggerLevels[loggerName]; ok {
		return lvl
	}
	candidate := loggerName
	for {
		dot := strings.LastIndex(candidate, ".")
		if dot <= 0 {
			break
		}
		candidate = candidate[:dot]
		if lvl, ok := c.LoggerLevels[candidate]; ok {
			return lvl
		}
	}
	return c.RootLevel
}

type ConfigurationProvider interface {
	Name() string
	Priority() int
	Load() (Config, bool, error)
}

func LoadConfigDefault(providers ...ConfigurationProvider) (Config, error) {
	for _, p := range providers {
		if cfg, ok, err := p.Load(); err != nil {
			return Config{}, err
		} else if ok {
			return applyEnvOverrides(cfg), nil
		}
	}

	extPath := strings.TrimSpace(os.Getenv("CDAC_LOGGING_CONFIG"))
	if extPath == "" {
		extPath = strings.TrimSpace(os.Getenv("GENERIC_LOGGING_CONFIG"))
	}
	if extPath != "" {
		cfg, err := LoadConfigFile(extPath)
		if err != nil {
			return Config{}, err
		}
		return applyEnvOverrides(cfg), nil
	}

	candidates := []string{
		"cdac-logging.yaml",
		"cdac-logging.yml",
		"cdac-logging.properties",
		"generic-logging.properties",
	}
	for _, path := range candidates {
		if info, err := os.Stat(path); err == nil && !info.IsDir() {
			cfg, err := LoadConfigFile(path)
			if err != nil {
				return Config{}, err
			}
			return applyEnvOverrides(cfg), nil
		}
	}
	return applyEnvOverrides(DefaultConfig()), nil
}

func LoadConfigFile(path string) (Config, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return Config{}, fmt.Errorf("failed to read config file %s: %w", path, err)
	}
	ext := strings.ToLower(filepath.Ext(path))
	if ext == ".yaml" || ext == ".yml" || ext == ".json" {
		return LoadYAMLString(string(data))
	}
	return ConfigFromProperties(string(data)), nil
}

func LoadYAMLString(content string) (Config, error) {
	root, err := ParseYAMLObject(content)
	if err != nil {
		return Config{}, err
	}
	return ConfigFromMap(root), nil
}

func ConfigFromProperties(content string) Config {
	props := make(map[string]string)
	for _, rawLine := range strings.Split(strings.ReplaceAll(content, "\r\n", "\n"), "\n") {
		line := strings.TrimSpace(rawLine)
		if line == "" || strings.HasPrefix(line, "#") || strings.HasPrefix(line, "!") {
			continue
		}
		idx := strings.IndexAny(line, "=:")
		if idx <= 0 {
			continue
		}
		props[strings.TrimSpace(line[:idx])] = strings.TrimSpace(line[idx+1:])
	}

	cfg := DefaultConfig()
	if lvl, ok := api.ParseLevel(props["logging.level"], api.InfoLevel); ok {
		cfg.RootLevel = lvl
	}
	if p := props["logging.pattern"]; p != "" {
		cfg.Pattern = p
	}
	if fp := props["logging.file.path"]; fp != "" {
		cfg.FilePath = fp
	}
	if ck := props["logging.correlationKey"]; ck != "" {
		cfg.CorrelationKey = ck
	}
	for k, v := range props {
		if strings.HasPrefix(k, "logging.level.") {
			lname := strings.TrimSpace(strings.TrimPrefix(k, "logging.level."))
			if lvl, ok := api.ParseLevel(v, api.InfoLevel); ok && lname != "" {
				cfg.LoggerLevels[lname] = lvl
			}
		}
	}
	if appRaw := props["logging.appender"]; appRaw != "" {
		var apps []AppenderConfig
		for _, part := range strings.Split(appRaw, ",") {
			name := strings.ToLower(strings.TrimSpace(part))
			if name == "" {
				continue
			}
			apps = append(apps, AppenderConfig{
				Name:     name,
				Type:     name,
				Enabled:  true,
				Layout:   "pattern",
				Pattern:  cfg.Pattern,
				FilePath: cfg.FilePath,
				Append:   true,
			})
		}
		if len(apps) > 0 {
			cfg.Appenders = apps
		}
	}
	return cfg
}

func ConfigFromMap(root map[string]any) Config {
	cfg := DefaultConfig()
	section := root
	if nested, ok := root["logging"].(map[string]any); ok {
		section = nested
	}
	if lvl, ok := api.ParseLevel(asString(section["level"]), api.InfoLevel); ok {
		cfg.RootLevel = lvl
	}
	if ck := asString(section["correlationKey"]); ck != "" {
		cfg.CorrelationKey = ck
	}
	if loggers, ok := section["loggers"].(map[string]any); ok {
		for k, v := range loggers {
			if lvl, ok := api.ParseLevel(asString(v), api.InfoLevel); ok {
				cfg.LoggerLevels[k] = lvl
			}
		}
	}
	if procs, ok := section["processors"].([]any); ok {
		for _, item := range procs {
			if pm, ok := item.(map[string]any); ok {
				cfg.Processors = append(cfg.Processors, ProcessorConfig{
					Type:    strings.ToLower(asString(pm["type"])),
					Options: pm,
				})
			}
		}
	}
	if filters, ok := section["filters"].([]any); ok {
		for _, item := range filters {
			if fm, ok := item.(map[string]any); ok {
				cfg.Filters = append(cfg.Filters, FilterConfig{
					Type:    strings.ToLower(asString(fm["type"])),
					Options: fm,
				})
			}
		}
	}
	if appMap, ok := section["appenders"].(map[string]any); ok {
		var apps []AppenderConfig
		for name, rawApp := range appMap {
			am, ok := rawApp.(map[string]any)
			if !ok {
				continue
			}
			var appLvl *api.Level
			if parsed, ok := api.ParseLevel(asString(am["level"]), api.InfoLevel); ok {
				appLvl = &parsed
			}
			pat := asString(am["pattern"])
			if pat == "" {
				pat = DefaultPattern
			}
			fp := asString(am["filePath"])
			if fp == "" {
				fp = DefaultFilePath
			}
			layout := strings.ToLower(asString(am["layout"]))
			if layout == "" {
				layout = "pattern"
			}
			rp := RollingPolicyConfig{MaxFileSize: "10MB", MaxHistory: 5}
			if rawRp, ok := am["rollingPolicy"].(map[string]any); ok {
				if mfs := asString(rawRp["maxFileSize"]); mfs != "" {
					rp.MaxFileSize = mfs
				}
				if mh := asInt(rawRp["maxHistory"], 5); mh > 0 {
					rp.MaxHistory = mh
				}
				rp.FileNamePattern = asString(rawRp["fileNamePattern"])
				rp.RollOnDate = asBool(rawRp["rollOnDate"], false)
			}
			apps = append(apps, AppenderConfig{
				Name:          name,
				Type:          strings.ToLower(asString(am["type"])),
				Enabled:       asBool(am["enabled"], true),
				Level:         appLvl,
				Layout:        layout,
				Pattern:       pat,
				FilePath:      fp,
				Append:        asBool(am["append"], true),
				RollingPolicy: rp,
			})
		}
		if len(apps) > 0 {
			cfg.Appenders = apps
		}
	}
	return cfg
}

func applyEnvOverrides(base Config) Config {
	lvlStr := strings.TrimSpace(os.Getenv("CDAC_LOGGING_LEVEL"))
	appStr := strings.TrimSpace(os.Getenv("CDAC_LOGGING_APPENDER"))
	patStr := strings.TrimSpace(os.Getenv("CDAC_LOGGING_PATTERN"))
	fpStr := strings.TrimSpace(os.Getenv("CDAC_LOGGING_FILE_PATH"))
	if lvlStr == "" && appStr == "" && patStr == "" && fpStr == "" {
		return base
	}
	if lvl, ok := api.ParseLevel(lvlStr, base.RootLevel); ok {
		base.RootLevel = lvl
	}
	if patStr != "" {
		base.Pattern = patStr
	}
	if fpStr != "" {
		base.FilePath = fpStr
	}
	if appStr != "" {
		var apps []AppenderConfig
		for _, part := range strings.Split(appStr, ",") {
			n := strings.ToLower(strings.TrimSpace(part))
			if n != "" {
				apps = append(apps, AppenderConfig{
					Name:     n,
					Type:     n,
					Enabled:  true,
					Layout:   "pattern",
					Pattern:  base.Pattern,
					FilePath: base.FilePath,
					Append:   true,
				})
			}
		}
		if len(apps) > 0 {
			base.Appenders = apps
		}
	} else {
		for i := range base.Appenders {
			if patStr != "" {
				base.Appenders[i].Pattern = patStr
			}
			if fpStr != "" {
				base.Appenders[i].FilePath = fpStr
			}
		}
	}
	return base
}

func asString(v any) string {
	if v == nil {
		return ""
	}
	return fmt.Sprint(v)
}

func asBool(v any, fallback bool) bool {
	switch t := v.(type) {
	case bool:
		return t
	case string:
		if b, err := strconv.ParseBool(strings.TrimSpace(t)); err == nil {
			return b
		}
	}
	return fallback
}

func asInt(v any, fallback int) int {
	switch t := v.(type) {
	case int:
		return t
	case int64:
		return int(t)
	case float64:
		return int(t)
	case string:
		if i, err := strconv.Atoi(strings.TrimSpace(t)); err == nil {
			return i
		}
	}
	return fallback
}
