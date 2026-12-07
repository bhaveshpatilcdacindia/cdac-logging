package core

import (
	"strings"

	"github.com/cdac/logging/api"
)

// Processor transforms or enriches LogEvent before filtering and dispatch.
// Returning false suppresses the event.
type Processor interface {
	Process(event api.LogEvent) (api.LogEvent, bool)
}

type CorrelationProcessor struct {
	CorrelationKey string
}

func (p *CorrelationProcessor) Process(event api.LogEvent) (api.LogEvent, bool) {
	if event.CorrelationID != "" {
		return event, true
	}
	key := p.CorrelationKey
	if key == "" {
		key = DefaultCorrelationKey
	}
	if cid, ok := event.Context[key]; ok && cid != "" {
		event.CorrelationID = cid
	}
	return event, true
}

type RedactProcessor struct {
	Keys map[string]struct{}
	Mask string
}

func NewRedactProcessor(keys []string, mask string) *RedactProcessor {
	set := make(map[string]struct{}, len(keys))
	for _, k := range keys {
		set[strings.ToLower(k)] = struct{}{}
	}
	if mask == "" {
		mask = "***"
	}
	return &RedactProcessor{Keys: set, Mask: mask}
}

func (p *RedactProcessor) Process(event api.LogEvent) (api.LogEvent, bool) {
	if len(p.Keys) == 0 {
		return event, true
	}
	if len(event.Fields) > 0 {
		updated := make(map[string]any, len(event.Fields))
		for k, v := range event.Fields {
			if _, redact := p.Keys[strings.ToLower(k)]; redact {
				updated[k] = p.Mask
			} else {
				updated[k] = v
			}
		}
		event.Fields = updated
	}
	if len(event.Context) > 0 {
		updated := make(map[string]string, len(event.Context))
		for k, v := range event.Context {
			if _, redact := p.Keys[strings.ToLower(k)]; redact {
				updated[k] = p.Mask
			} else {
				updated[k] = v
			}
		}
		event.Context = updated
	}
	return event, true
}
