package api

import "sync"

// Marker represents a hierarchical tag attached to log events independently of logger names.
type Marker struct {
	name string
	mu   sync.RWMutex
	refs []*Marker
}

func NewMarker(name string) *Marker {
	return &Marker{name: name}
}

func (m *Marker) Name() string {
	if m == nil {
		return ""
	}
	return m.name
}

func (m *Marker) Add(ref *Marker) {
	if m == nil || ref == nil || ref == m {
		return
	}
	m.mu.Lock()
	defer m.mu.Unlock()
	for _, existing := range m.refs {
		if existing.name == ref.name {
			return
		}
	}
	m.refs = append(m.refs, ref)
}

func (m *Marker) Contains(target *Marker) bool {
	if m == nil || target == nil {
		return false
	}
	if m.name == target.name {
		return true
	}
	m.mu.RLock()
	defer m.mu.RUnlock()
	for _, ref := range m.refs {
		if ref.Contains(target) {
			return true
		}
	}
	return false
}
