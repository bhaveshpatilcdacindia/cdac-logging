package logging_test

import (
	"context"
	"encoding/json"
	"errors"
	"log/slog"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/cdac/logging/api"
	"github.com/cdac/logging/backend"
	"github.com/cdac/logging/core"
	"github.com/cdac/logging/logging"
)

func TestContextAndSlogBridge(t *testing.T) {
	tmp := t.TempDir()
	outFile := filepath.Join(tmp, "events.jsonl")
	cfg, err := logging.LoadYAMLString(`
schemaVersion: 1
logging:
  level: DEBUG
  correlationKey: correlationId
  appenders:
    file:
      type: file
      enabled: true
      layout: json
      filePath: "` + filepath.ToSlash(outFile) + `"
      append: false
`)
	if err != nil {
		t.Fatalf("LoadYAMLString failed: %v", err)
	}

	mgr, err := logging.NewManager(cfg)
	if err != nil {
		t.Fatalf("NewManager failed: %v", err)
	}
	defer mgr.Shutdown()

	ctx := logging.WithCorrelation(context.Background(), "go-corr-1")
	slogger := slog.New(mgr.SlogHandler("com.cdac.GoSlog"))
	slogger.InfoContext(ctx, "slog message", "user", "alice")
	mgr.GetLogger("com.cdac.Order").ErrorCtx(ctx, "failed {}", errors.New("boom"), "ord-1")
	mgr.Shutdown()

	data, err := os.ReadFile(outFile)
	if err != nil {
		t.Fatalf("ReadFile failed: %v", err)
	}
	lines := strings.Split(strings.TrimSpace(string(data)), "\n")
	if len(lines) != 2 {
		t.Fatalf("expected 2 lines, got %d", len(lines))
	}
	var first, second map[string]any
	_ = json.Unmarshal([]byte(lines[0]), &first)
	_ = json.Unmarshal([]byte(lines[1]), &second)
	if first["correlationId"] != "go-corr-1" || second["correlationId"] != "go-corr-1" {
		t.Fatalf("correlationId mismatch: %v %v", first, second)
	}
	if second["message"] != "failed ord-1" {
		t.Fatalf("unexpected message: %v", second["message"])
	}
}

func TestCustomPluginAndRollingFile(t *testing.T) {
	tmp := t.TempDir()
	rollFile := filepath.Join(tmp, "rolling.log")
	cfg, err := logging.LoadYAMLString(`
schemaVersion: 1
logging:
  level: INFO
  appenders:
    rolling:
      type: rolling-file
      enabled: true
      layout: pattern
      pattern: "[%level] %logger - %msg%n"
      filePath: "` + filepath.ToSlash(rollFile) + `"
      rollingPolicy:
        maxFileSize: "150B"
        maxHistory: 2
        fileNamePattern: "` + filepath.ToSlash(filepath.Join(tmp, "rolling-%i.log")) + `"
`)
	if err != nil {
		t.Fatalf("LoadYAMLString failed: %v", err)
	}

	mgr, err := logging.NewManager(cfg)
	if err != nil {
		t.Fatalf("NewManager failed: %v", err)
	}
	l := mgr.GetLogger("RollTest")
	for i := 1; i <= 5; i++ {
		l.Info("Event number 0{} - padding text to trigger rollover", i)
	}
	mgr.Shutdown()

	for _, name := range []string{"rolling.log", "rolling-1.log", "rolling-2.log"} {
		if _, err := os.Stat(filepath.Join(tmp, name)); err != nil {
			t.Fatalf("missing expected file %s: %v", name, err)
		}
	}
	if _, err := os.Stat(filepath.Join(tmp, "rolling-3.log")); !os.IsNotExist(err) {
		t.Fatalf("rolling-3.log should not exist")
	}

	// Verify custom appender plugin registration on instance registry
	var seen []string
	mgr.Registry().RegisterAppender("go-mem", func(ac core.AppenderConfig, layout backend.Layout) (backend.Appender, error) {
		return &memAppender{name: ac.Name, layout: layout, out: &seen}, nil
	})
	_ = mgr.Reconfigure(core.Config{
		RootLevel: api.InfoLevel,
		Appenders: []core.AppenderConfig{{Name: "mem", Type: "go-mem", Enabled: true, Layout: "pattern", Pattern: "%level:%msg"}},
	})
	mgr.GetLogger("Custom").Info("ok")
	if len(seen) != 1 || seen[0] != "INFO:ok" {
		t.Fatalf("unexpected custom appender output: %v", seen)
	}
}

type memAppender struct {
	name    string
	layout  backend.Layout
	started bool
	out     *[]string
}

func (m *memAppender) Name() string           { return m.name }
func (m *memAppender) Layout() backend.Layout { return m.layout }
func (m *memAppender) IsStarted() bool        { return m.started }
func (m *memAppender) Start() error           { m.started = true; return nil }
func (m *memAppender) Stop() error            { m.started = false; return nil }
func (m *memAppender) Append(e api.LogEvent)  { *m.out = append(*m.out, m.layout.Format(e)) }
