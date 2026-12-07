package backend

import (
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/cdac/logging/api"
	"github.com/cdac/logging/core"
)

type Appender interface {
	Name() string
	Layout() Layout
	Start() error
	Stop() error
	IsStarted() bool
	Append(event api.LogEvent)
}

type ConsoleAppender struct {
	name    string
	layout  Layout
	writer  io.Writer
	mu      sync.Mutex
	started bool
}

func NewConsoleAppender(name string, layout Layout, writer io.Writer) *ConsoleAppender {
	if name == "" {
		name = "CONSOLE"
	}
	if layout == nil {
		layout = NewPatternLayout("")
	}
	if writer == nil {
		writer = os.Stdout
	}
	return &ConsoleAppender{name: name, layout: layout, writer: writer}
}

func (c *ConsoleAppender) Name() string    { return c.name }
func (c *ConsoleAppender) Layout() Layout  { return c.layout }
func (c *ConsoleAppender) IsStarted() bool { return c.started }
func (c *ConsoleAppender) Start() error    { c.started = true; return nil }
func (c *ConsoleAppender) Stop() error     { c.started = false; return nil }

func (c *ConsoleAppender) Append(event api.LogEvent) {
	if !c.started {
		return
	}
	formatted := c.layout.Format(event)
	c.mu.Lock()
	defer c.mu.Unlock()
	_, _ = io.WriteString(c.writer, formatted)
}

type FileAppender struct {
	name     string
	filePath string
	layout   Layout
	append   bool
	mu       sync.Mutex
	started  bool
	file     *os.File
}

func NewFileAppender(name, filePath string, layout Layout, appendMode bool) *FileAppender {
	if name == "" {
		name = "FILE"
	}
	if layout == nil {
		layout = NewPatternLayout("")
	}
	return &FileAppender{
		name:     name,
		filePath: filePath,
		layout:   layout,
		append:   appendMode,
	}
}

func (f *FileAppender) Name() string    { return f.name }
func (f *FileAppender) Layout() Layout  { return f.layout }
func (f *FileAppender) IsStarted() bool { return f.started }

func (f *FileAppender) Start() error {
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.started {
		return nil
	}
	if err := os.MkdirAll(filepath.Dir(f.filePath), 0o755); err != nil {
		return err
	}
	flags := os.O_CREATE | os.O_WRONLY
	if f.append {
		flags |= os.O_APPEND
	} else {
		flags |= os.O_TRUNC
	}
	fh, err := os.OpenFile(f.filePath, flags, 0o644)
	if err != nil {
		return err
	}
	f.file = fh
	f.started = true
	return nil
}

func (f *FileAppender) Stop() error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.started = false
	if f.file != nil {
		err := f.file.Close()
		f.file = nil
		return err
	}
	return nil
}

func (f *FileAppender) Append(event api.LogEvent) {
	if !f.started {
		return
	}
	formatted := f.layout.Format(event)
	f.mu.Lock()
	defer f.mu.Unlock()
	if !f.started || f.file == nil {
		return
	}
	_, _ = io.WriteString(f.file, formatted)
}

type RollingPolicy struct {
	MaxFileSizeBytes int64
	MaxHistory       int
	FileNamePattern  string
	RollOnDate       bool
}

func RollingPolicyFromConfig(cfg core.RollingPolicyConfig) (RollingPolicy, error) {
	sizeBytes, err := ParseByteSize(cfg.MaxFileSize)
	if err != nil {
		return RollingPolicy{}, err
	}
	maxHist := cfg.MaxHistory
	if maxHist <= 0 {
		maxHist = 5
	}
	return RollingPolicy{
		MaxFileSizeBytes: sizeBytes,
		MaxHistory:       maxHist,
		FileNamePattern:  cfg.FileNamePattern,
		RollOnDate:       cfg.RollOnDate,
	}, nil
}

func (rp RollingPolicy) ResolveArchivePath(activeFile string, index int, activeDate time.Time) string {
	if strings.TrimSpace(rp.FileNamePattern) == "" {
		ext := filepath.Ext(activeFile)
		stem := strings.TrimSuffix(filepath.Base(activeFile), ext)
		return filepath.Join(filepath.Dir(activeFile), fmt.Sprintf("%s-%d%s", stem, index, ext))
	}
	resolved := strings.ReplaceAll(rp.FileNamePattern, "%i", strconv.Itoa(index))
	if dStart := strings.Index(resolved, "%d{"); dStart >= 0 {
		if dEndRel := strings.IndexByte(resolved[dStart+3:], '}'); dEndRel >= 0 {
			dEnd := dStart + 3 + dEndRel
			fmtStr := resolved[dStart+3 : dEnd]
			goLayout := translateCanonicalDate(fmtStr)
			resolved = resolved[:dStart] + activeDate.Format(goLayout) + resolved[dEnd+1:]
		}
	}
	return resolved
}

func ParseByteSize(raw string) (int64, error) {
	if strings.TrimSpace(raw) == "" {
		return 10 * 1024 * 1024, nil
	}
	norm := strings.ToUpper(strings.TrimSpace(raw))
	mult := int64(1)
	numPart := norm
	switch {
	case strings.HasSuffix(norm, "GB"):
		mult = 1024 * 1024 * 1024
		numPart = strings.TrimSuffix(norm, "GB")
	case strings.HasSuffix(norm, "MB"):
		mult = 1024 * 1024
		numPart = strings.TrimSuffix(norm, "MB")
	case strings.HasSuffix(norm, "KB"):
		mult = 1024
		numPart = strings.TrimSuffix(norm, "KB")
	case strings.HasSuffix(norm, "B"):
		mult = 1
		numPart = strings.TrimSuffix(norm, "B")
	}
	val, err := strconv.ParseInt(strings.TrimSpace(numPart), 10, 64)
	if err != nil || val <= 0 {
		return 0, fmt.Errorf("invalid maxFileSize: %s", raw)
	}
	return val * mult, nil
}

type RollingFileAppender struct {
	name         string
	filePath     string
	layout       Layout
	policy       RollingPolicy
	append       bool
	mu           sync.Mutex
	started      bool
	file         *os.File
	currentBytes int64
	activeDate   time.Time
}

func NewRollingFileAppender(name, filePath string, layout Layout, policy RollingPolicy, appendMode bool) *RollingFileAppender {
	if name == "" {
		name = "ROLLING_FILE"
	}
	if layout == nil {
		layout = NewPatternLayout("")
	}
	if policy.MaxFileSizeBytes <= 0 {
		policy.MaxFileSizeBytes = 10 * 1024 * 1024
	}
	if policy.MaxHistory <= 0 {
		policy.MaxHistory = 5
	}
	return &RollingFileAppender{
		name:     name,
		filePath: filePath,
		layout:   layout,
		policy:   policy,
		append:   appendMode,
	}
}

func (r *RollingFileAppender) Name() string    { return r.name }
func (r *RollingFileAppender) Layout() Layout  { return r.layout }
func (r *RollingFileAppender) IsStarted() bool { return r.started }

func (r *RollingFileAppender) Start() error {
	r.mu.Lock()
	defer r.mu.Unlock()
	if r.started {
		return nil
	}
	if err := os.MkdirAll(filepath.Dir(r.filePath), 0o755); err != nil {
		return err
	}
	flags := os.O_CREATE | os.O_WRONLY
	if r.append {
		flags |= os.O_APPEND
	} else {
		flags |= os.O_TRUNC
	}
	fh, err := os.OpenFile(r.filePath, flags, 0o644)
	if err != nil {
		return err
	}
	var size int64
	if r.append {
		if info, err := fh.Stat(); err == nil {
			size = info.Size()
		}
	}
	r.file = fh
	r.currentBytes = size
	r.activeDate = time.Now()
	r.started = true
	return nil
}

func (r *RollingFileAppender) Stop() error {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.started = false
	if r.file != nil {
		err := r.file.Close()
		r.file = nil
		return err
	}
	return nil
}

func (r *RollingFileAppender) Append(event api.LogEvent) {
	if !r.started {
		return
	}
	formatted := r.layout.Format(event)
	byteLen := int64(len(formatted))

	r.mu.Lock()
	defer r.mu.Unlock()
	if !r.started || r.file == nil {
		return
	}
	today := time.Now()
	sizeExceeded := r.currentBytes > 0 && (r.currentBytes+byteLen) > r.policy.MaxFileSizeBytes
	dateRolled := r.policy.RollOnDate && today.Format("2006-01-02") != r.activeDate.Format("2006-01-02")
	if sizeExceeded || dateRolled {
		_ = r.rollover(today)
	}
	if r.file != nil {
		n, _ := io.WriteString(r.file, formatted)
		r.currentBytes += int64(n)
	}
}

func (r *RollingFileAppender) rollover(newDate time.Time) error {
	if r.file != nil {
		_ = r.file.Close()
		r.file = nil
	}
	oldest := r.policy.ResolveArchivePath(r.filePath, r.policy.MaxHistory, r.activeDate)
	_ = os.Remove(oldest)

	for i := r.policy.MaxHistory - 1; i >= 1; i-- {
		src := r.policy.ResolveArchivePath(r.filePath, i, r.activeDate)
		dst := r.policy.ResolveArchivePath(r.filePath, i+1, r.activeDate)
		if _, err := os.Stat(src); err == nil {
			_ = os.MkdirAll(filepath.Dir(dst), 0o755)
			_ = os.Rename(src, dst)
		}
	}
	if _, err := os.Stat(r.filePath); err == nil {
		first := r.policy.ResolveArchivePath(r.filePath, 1, r.activeDate)
		_ = os.MkdirAll(filepath.Dir(first), 0o755)
		_ = os.Rename(r.filePath, first)
	}
	fh, err := os.OpenFile(r.filePath, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o644)
	if err != nil {
		return err
	}
	r.file = fh
	r.currentBytes = 0
	r.activeDate = newDate
	return nil
}
