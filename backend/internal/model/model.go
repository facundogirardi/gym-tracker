// Package model define las entidades de la aplicación.
package model

import "time"

// Roles de usuario.
const (
	RoleAdmin  = "admin"
	RoleMember = "member"
)

// User es una cuenta que puede iniciar sesión.
type User struct {
	ID           string    `json:"id" firestore:"-"`
	Username     string    `json:"username" firestore:"username"`
	DisplayName  string    `json:"display_name" firestore:"display_name"`
	Role         string    `json:"role" firestore:"role"`
	PasswordHash string    `json:"-" firestore:"password_hash"`
	Disabled     bool      `json:"disabled" firestore:"disabled"`
	MustChange   bool      `json:"must_change_password" firestore:"must_change"`
	CreatedAt    time.Time `json:"created_at" firestore:"created_at"`
	LastLogin    time.Time `json:"last_login,omitzero" firestore:"last_login"`
	LastSync     time.Time `json:"last_sync,omitzero" firestore:"last_sync"`
}

// Session es una sesión iniciada. El ID es el hash SHA-256 del token de la cookie:
// si alguien lee la base, no puede usar las sesiones.
type Session struct {
	ID        string    `firestore:"-"`
	UserID    string    `firestore:"user_id"`
	CreatedAt time.Time `firestore:"created_at"`
	ExpiresAt time.Time `firestore:"expires_at"`
	IP        string    `firestore:"ip"`
	UserAgent string    `firestore:"user_agent"`
}

// AuditEntry registra una acción relevante.
type AuditEntry struct {
	ID       string    `json:"id" firestore:"-"`
	Time     time.Time `json:"time" firestore:"time"`
	UserID   string    `json:"user_id" firestore:"user_id"`
	Username string    `json:"username" firestore:"username"`
	Action   string    `json:"action" firestore:"action"`
	Target   string    `json:"target" firestore:"target"`
	IP       string    `json:"ip" firestore:"ip"`
}

// Tipos de ítem que se sincronizan.
const (
	KindExercise    = "exercise"    // ejercicio propio (los del catálogo vienen de /api/catalog)
	KindRoutine     = "routine"     // rutina con sus días y ejercicios
	KindWorkout     = "workout"     // entrenamiento hecho, con sus series
	KindMeasurement = "measurement" // peso y medidas corporales de un día
)

// Kinds son los tipos válidos.
var Kinds = []string{KindExercise, KindRoutine, KindWorkout, KindMeasurement}

// Item es la unidad de sincronización: cada rutina, entrenamiento, medida o ejercicio propio
// de un usuario. El cliente genera el ID (así puede crear sin conexión) y UpdatedAt (con su
// reloj); gana la versión con UpdatedAt más nuevo. Seq lo pone el servidor al guardar y
// crece siempre: el cliente pide "lo que cambió después de Seq N".
type Item struct {
	UserID    string `json:"-" firestore:"user_id"`
	Kind      string `json:"kind" firestore:"kind"`
	ID        string `json:"id" firestore:"id"`
	UpdatedAt int64  `json:"updated_at" firestore:"updated_at"` // ms Unix, reloj del cliente
	Deleted   bool   `json:"deleted" firestore:"deleted"`       // borrado lógico: el borrado también se sincroniza
	Data      string `json:"-" firestore:"data"`                // JSON validado (vacío si Deleted)
	Seq       int64  `json:"seq" firestore:"seq"`               // orden de guardado en el servidor
}

// Key identifica un ítem dentro de un usuario.
func (it Item) Key() string { return it.Kind + ":" + it.ID }
