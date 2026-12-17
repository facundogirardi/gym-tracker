package store

import (
	"bytes"
	"context"
	"encoding/gob"
	"errors"
	"maps"
	"os"
	"path/filepath"
	"slices"
	"sort"
	"strings"
	"sync"

	"github.com/facundogirardi/gym-tracker/internal/model"
)

// Memory guarda todo en memoria. Si path no está vacío, persiste en un archivo (gob)
// después de cada escritura (para desarrollo local).
type Memory struct {
	mu   sync.RWMutex
	path string
	d    memData
}

type memData struct {
	Users    map[string]model.User
	Sessions map[string]model.Session
	Items    map[string]map[string]model.Item // usuario → Key() → ítem
	Audit    []model.AuditEntry
}

// NewMemory crea el store. Con path, carga el archivo si existe.
func NewMemory(path string) (*Memory, error) {
	m := &Memory{path: path, d: memData{
		Users: map[string]model.User{}, Sessions: map[string]model.Session{}, Items: map[string]map[string]model.Item{},
	}}
	if path == "" {
		return m, nil
	}
	b, err := os.ReadFile(path)
	if errors.Is(err, os.ErrNotExist) {
		return m, nil
	}
	if err != nil {
		return nil, err
	}
	if err := gob.NewDecoder(bytes.NewReader(b)).Decode(&m.d); err != nil {
		return nil, err
	}
	if m.d.Items == nil {
		m.d.Items = map[string]map[string]model.Item{}
	}
	if m.d.Sessions == nil {
		m.d.Sessions = map[string]model.Session{}
	}
	return m, nil
}

// save debe llamarse con el lock tomado.
func (m *Memory) save() error {
	if m.path == "" {
		return nil
	}
	var buf bytes.Buffer
	if err := gob.NewEncoder(&buf).Encode(m.d); err != nil {
		return err
	}
	if err := os.MkdirAll(filepath.Dir(m.path), 0o700); err != nil {
		return err
	}
	tmp := m.path + ".tmp"
	if err := os.WriteFile(tmp, buf.Bytes(), 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, m.path)
}

func (m *Memory) Close() error { return nil }

// ---- usuarios

func (m *Memory) CountUsers(context.Context) (int, error) {
	m.mu.RLock()
	defer m.mu.RUnlock()
	return len(m.d.Users), nil
}

func (m *Memory) ListUsers(context.Context) ([]model.User, error) {
	m.mu.RLock()
	defer m.mu.RUnlock()
	out := slices.Collect(maps.Values(m.d.Users))
	sort.Slice(out, func(i, j int) bool { return out[i].Username < out[j].Username })
	return out, nil
}

func (m *Memory) GetUser(_ context.Context, id string) (model.User, error) {
	m.mu.RLock()
	defer m.mu.RUnlock()
	u, ok := m.d.Users[id]
	if !ok {
		return u, ErrNotFound
	}
	return u, nil
}

func (m *Memory) GetUserByUsername(_ context.Context, username string) (model.User, error) {
	m.mu.RLock()
	defer m.mu.RUnlock()
	for _, u := range m.d.Users {
		if strings.EqualFold(u.Username, username) {
			return u, nil
		}
	}
	return model.User{}, ErrNotFound
}

func (m *Memory) CreateUser(_ context.Context, u model.User) (model.User, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	for _, x := range m.d.Users {
		if strings.EqualFold(x.Username, u.Username) {
			return u, ErrConflict
		}
	}
	u.ID, u.CreatedAt = NewID(), now()
	m.d.Users[u.ID] = u
	return u, m.save()
}

func (m *Memory) UpdateUser(_ context.Context, u model.User) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	if _, ok := m.d.Users[u.ID]; !ok {
		return ErrNotFound
	}
	m.d.Users[u.ID] = u
	return m.save()
}

func (m *Memory) DeleteUser(_ context.Context, id string) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	delete(m.d.Users, id)
	delete(m.d.Items, id)
	for k, s := range m.d.Sessions {
		if s.UserID == id {
			delete(m.d.Sessions, k)
		}
	}
	return m.save()
}

// ---- sesiones

func (m *Memory) CreateSession(_ context.Context, s model.Session) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.d.Sessions[s.ID] = s
	// limpieza oportunista de sesiones vencidas
	for k, x := range m.d.Sessions {
		if s.CreatedAt.After(x.ExpiresAt) {
			delete(m.d.Sessions, k)
		}
	}
	return m.save()
}

func (m *Memory) GetSession(_ context.Context, id string) (model.Session, error) {
	m.mu.RLock()
	defer m.mu.RUnlock()
	s, ok := m.d.Sessions[id]
	if !ok {
		return s, ErrNotFound
	}
	return s, nil
}

func (m *Memory) DeleteSession(_ context.Context, id string) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	delete(m.d.Sessions, id)
	return m.save()
}

func (m *Memory) DeleteUserSessions(_ context.Context, userID string) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	for k, s := range m.d.Sessions {
		if s.UserID == userID {
			delete(m.d.Sessions, k)
		}
	}
	return m.save()
}

// ---- ítems

func (m *Memory) GetItems(_ context.Context, userID string, keys []string) (map[string]model.Item, error) {
	m.mu.RLock()
	defer m.mu.RUnlock()
	out := map[string]model.Item{}
	for _, k := range keys {
		if it, ok := m.d.Items[userID][k]; ok {
			out[k] = it
		}
	}
	return out, nil
}

func (m *Memory) PutItems(_ context.Context, userID string, items []model.Item) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	um := m.d.Items[userID]
	if um == nil {
		um = map[string]model.Item{}
		m.d.Items[userID] = um
	}
	for _, it := range items {
		it.UserID = userID
		um[it.Key()] = it
	}
	return m.save()
}

func (m *Memory) ItemsSince(_ context.Context, userID string, since int64, limit int) ([]model.Item, error) {
	m.mu.RLock()
	defer m.mu.RUnlock()
	var out []model.Item
	for _, it := range m.d.Items[userID] {
		if it.Seq > since {
			out = append(out, it)
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Seq < out[j].Seq })
	if len(out) > limit {
		out = out[:limit]
	}
	return out, nil
}

func (m *Memory) CountItems(_ context.Context, userID string) (int, error) {
	m.mu.RLock()
	defer m.mu.RUnlock()
	return len(m.d.Items[userID]), nil
}

// ---- auditoría

func (m *Memory) AddAudit(_ context.Context, e model.AuditEntry) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	e.ID = NewID()
	m.d.Audit = append(m.d.Audit, e)
	if len(m.d.Audit) > 2000 {
		m.d.Audit = m.d.Audit[len(m.d.Audit)-2000:]
	}
	return m.save()
}

func (m *Memory) ListAudit(_ context.Context, limit int) ([]model.AuditEntry, error) {
	m.mu.RLock()
	defer m.mu.RUnlock()
	var out []model.AuditEntry
	for i := len(m.d.Audit) - 1; i >= 0 && len(out) < limit; i-- {
		out = append(out, m.d.Audit[i])
	}
	return out, nil
}
