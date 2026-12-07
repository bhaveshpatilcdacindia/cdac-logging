package core

import (
	"fmt"
	"strings"
	"sync/atomic"

	"github.com/cdac/logging/api"
)

type Filter interface {
	IsEnabled(loggerName string, level api.Level, marker *api.Marker) bool
	Accept(event api.LogEvent) bool
}

type LevelFilter struct {
	cfg atomic.Pointer[Config]
}

func NewLevelFilter(cfg Config) *LevelFilter {
	lf := &LevelFilter{}
	lf.cfg.Store(&cfg)
	return lf
}

func (f *LevelFilter) UpdateConfig(cfg Config) {
	f.cfg.Store(&cfg)
}

func (f *LevelFilter) IsEnabled(loggerName string, level api.Level, _ *api.Marker) bool {
	cfg := f.cfg.Load()
	if cfg == nil {
		return true
	}
	threshold := cfg.ResolveLevel(loggerName)
	return level.IsEnabledFor(threshold)
}

func (f *LevelFilter) Accept(event api.LogEvent) bool {
	return f.IsEnabled(event.LoggerName, event.Level, event.Marker)
}

type MarkerFilter struct {
	MarkerName string
	Mode       string
}

func (f *MarkerFilter) IsEnabled(_ string, _ api.Level, marker *api.Marker) bool {
	if marker == nil {
		return strings.EqualFold(f.Mode, "DENY")
	}
	matched := marker.Name() == f.MarkerName
	if strings.EqualFold(f.Mode, "DENY") {
		return !matched
	}
	return matched
}

func (f *MarkerFilter) Accept(event api.LogEvent) bool {
	return f.IsEnabled(event.LoggerName, event.Level, event.Marker)
}

type FieldFilter struct {
	Key           string
	ExpectedValue string
	HasExpected   bool
	Mode          string
}

func (f *FieldFilter) IsEnabled(_ string, _ api.Level, _ *api.Marker) bool {
	return true
}

func (f *FieldFilter) Accept(event api.LogEvent) bool {
	val, exists := event.Fields[f.Key]
	var matched bool
	if !f.HasExpected {
		matched = exists && val != nil
	} else {
		matched = exists && val != nil && fmt.Sprint(val) == f.ExpectedValue
	}
	if strings.EqualFold(f.Mode, "DENY") {
		return !matched
	}
	return matched
}
