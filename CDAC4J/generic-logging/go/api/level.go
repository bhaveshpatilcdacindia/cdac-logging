package api

import (
	"math"
	"strings"
)

// Level represents canonical severity thresholds matching spec/logging-spec.md.
type Level int

const (
	TraceLevel Level = 100
	DebugLevel Level = 200
	InfoLevel  Level = 300
	WarnLevel  Level = 400
	ErrorLevel Level = 500
	OffLevel   Level = math.MaxInt32
)

func (l Level) String() string {
	switch l {
	case TraceLevel:
		return "TRACE"
	case DebugLevel:
		return "DEBUG"
	case InfoLevel:
		return "INFO"
	case WarnLevel:
		return "WARN"
	case ErrorLevel:
		return "ERROR"
	case OffLevel:
		return "OFF"
	default:
		return "INFO"
	}
}

func (l Level) IsEnabledFor(threshold Level) bool {
	if threshold == OffLevel || l == OffLevel {
		return false
	}
	return int(l) >= int(threshold)
}

func ParseLevel(raw string, fallback Level) (Level, bool) {
	switch strings.ToUpper(strings.TrimSpace(raw)) {
	case "TRACE":
		return TraceLevel, true
	case "DEBUG":
		return DebugLevel, true
	case "INFO":
		return InfoLevel, true
	case "WARN", "WARNING":
		return WarnLevel, true
	case "ERROR", "CRITICAL", "FATAL":
		return ErrorLevel, true
	case "OFF":
		return OffLevel, true
	default:
		return fallback, false
	}
}
