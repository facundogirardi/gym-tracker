// Package store persiste los datos: en memoria con archivo (local y tests) o en Firestore (GCP).
package store

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"errors"
	"time"

	"github.com/facundogirardi/gym-tracker/internal/model"
)

// Errores comunes.
var (
	ErrNotFound = errors.New("no encontrado")
	ErrConflict = errors.New("ya existe")
)

// Store abstrae la persistencia.
type Store interface {
	// Usuarios
	CountUsers(ctx context.Context) (int, error)
	ListUsers(ctx context.Context) ([]model.User, error)
	GetUser(ctx context.Context, id string) (model.User, error)
	GetUserByUsername(ctx context.Context, username string) (model.User, error)
	CreateUser(ctx context.Context, u model.User) (model.User, error) // ErrConflict si el username existe
	UpdateUser(ctx context.Context, u model.User) error
	DeleteUser(ctx context.Context, id string) error // borra también sus sesiones e ítems

	// Sesiones
	CreateSession(ctx context.Context, s model.Session) error
	GetSession(ctx context.Context, id string) (model.Session, error)
	DeleteSession(ctx context.Context, id string) error
	DeleteUserSessions(ctx context.Context, userID string) error

	// Ítems sincronizados (rutinas, entrenamientos, medidas, ejercicios propios).
	// GetItems devuelve los que existen, por Key().
	GetItems(ctx context.Context, userID string, keys []string) (map[string]model.Item, error)
	PutItems(ctx context.Context, userID string, items []model.Item) error
	// ItemsSince devuelve los ítems con Seq > since, ordenados por Seq, como mucho limit.
	ItemsSince(ctx context.Context, userID string, since int64, limit int) ([]model.Item, error)
	CountItems(ctx context.Context, userID string) (int, error)

	// Auditoría
	AddAudit(ctx context.Context, e model.AuditEntry) error
	ListAudit(ctx context.Context, limit int) ([]model.AuditEntry, error)

	Close() error
}

// NewID genera un ID aleatorio.
func NewID() string {
	b := make([]byte, 12)
	_, _ = rand.Read(b)
	return hex.EncodeToString(b)
}

func now() time.Time { return time.Now().UTC().Truncate(time.Millisecond) }
