// Package api expone la API REST y sirve el frontend.
package api

import (
	"context"
	"crypto/subtle"
	"encoding/json"
	"log/slog"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"github.com/facundogirardi/gym-tracker/internal/auth"
	"github.com/facundogirardi/gym-tracker/internal/model"
	"github.com/facundogirardi/gym-tracker/internal/obs"
	"github.com/facundogirardi/gym-tracker/internal/store"
)

// Config de la API.
type Config struct {
	StaticDir     string        // frontend compilado; vacío = no se sirve
	SecureCookies bool          // true detrás de HTTPS (Cloud Run)
	SessionTTL    time.Duration // duración de la sesión
	RememberTTL   time.Duration // duración con "recordarme en este dispositivo"
	MetricsToken  string        // token para /metrics (además de la sesión de admin)
	MaxItems      int           // ítems por usuario (protege la capa gratuita)
	Version       string
}

// Server es la aplicación HTTP.
type Server struct {
	cfg     Config
	store   store.Store
	obs     *obs.Registry
	log     *slog.Logger
	ipLimit *auth.Limiter
	usLimit *auth.Limiter
	cache   *sessionCache
	now     func() time.Time

	// seqMu ordena las escrituras de la sincronización: cada lote toma Seq mayores que el
	// anterior y se guarda antes de que empiece el siguiente. Así quien lee "después de Seq N"
	// nunca se saltea un ítem que se estaba guardando (con una sola instancia de Cloud Run).
	seqMu   sync.Mutex
	lastSeq int64
}

// New crea el servidor.
func New(cfg Config, st store.Store, log *slog.Logger) *Server {
	if cfg.SessionTTL == 0 {
		cfg.SessionTTL = 12 * time.Hour
	}
	if cfg.RememberTTL == 0 {
		cfg.RememberTTL = 60 * 24 * time.Hour
	}
	if cfg.MaxItems == 0 {
		cfg.MaxItems = 20000
	}
	return &Server{
		cfg: cfg, store: st, obs: obs.New(), log: log,
		ipLimit: auth.NewLimiter(20, 15*time.Minute, 15*time.Minute),
		usLimit: auth.NewLimiter(5, 15*time.Minute, 15*time.Minute),
		cache:   &sessionCache{m: map[string]cachedSession{}},
		now:     time.Now,
	}
}

// Handler arma todas las rutas.
func (s *Server) Handler() http.Handler {
	mux := http.NewServeMux()
	// Públicas
	mux.HandleFunc("GET /api/health", func(w http.ResponseWriter, _ *http.Request) {
		writeJSON(w, 200, map[string]string{"status": "ok", "version": s.cfg.Version})
	})
	mux.HandleFunc("POST /api/auth/login", s.login)
	mux.HandleFunc("GET /api/meta", s.meta)

	// Con sesión
	a := func(pattern string, h http.HandlerFunc) { mux.Handle(pattern, s.requireUser(h)) }
	ad := func(pattern string, h http.HandlerFunc) { mux.Handle(pattern, s.requireUser(s.requireAdmin(h))) }

	a("POST /api/auth/logout", s.logout)
	a("GET /api/auth/me", s.me)
	a("POST /api/auth/password", s.changePassword)

	a("GET /api/catalog", s.catalog)
	a("POST /api/sync", s.sync)

	ad("GET /api/users", s.listUsers)
	ad("POST /api/users", s.createUser)
	ad("PATCH /api/users/{uid}", s.updateUser)
	ad("DELETE /api/users/{uid}", s.deleteUser)
	ad("GET /api/admin/overview", s.adminOverview)
	mux.HandleFunc("GET /metrics", s.prometheus)

	mux.HandleFunc("/api/", func(w http.ResponseWriter, _ *http.Request) { writeErr(w, 404, "ruta inexistente") })
	if s.cfg.StaticDir != "" {
		mux.Handle("/", spa(s.cfg.StaticDir))
	}
	return s.observe(securityHeaders(csrf(s.denyByDefault(mux))))
}

// publicAPI son las únicas rutas de /api que responden sin sesión.
var publicAPI = map[string]bool{"/api/health": true, "/api/meta": true, "/api/auth/login": true}

// denyByDefault es una segunda capa: aunque una ruta nueva se registre sin requireUser,
// nada de /api responde sin una sesión válida, salvo las rutas de publicAPI.
func (s *Server) denyByDefault(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if strings.HasPrefix(r.URL.Path, "/api/") && !publicAPI[r.URL.Path] {
			if _, ok := s.currentUser(r); !ok {
				writeErr(w, http.StatusUnauthorized, "sesión vencida o inexistente")
				return
			}
		}
		next.ServeHTTP(w, r)
	})
}

// ---- middleware

type ctxKey int

const (
	userKey ctxKey = iota + 1
	infoKey
)

// reqInfo lo crea observe y lo completa requireUser, para loguear quién hizo el pedido.
type reqInfo struct{ userID string }

func userFrom(r *http.Request) model.User { u, _ := r.Context().Value(userKey).(model.User); return u }

const cookieName = "gt_session"

func (s *Server) requireUser(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		u, ok := s.currentUser(r)
		if !ok {
			writeErr(w, http.StatusUnauthorized, "sesión vencida o inexistente")
			return
		}
		// Con contraseña temporal solo se puede cambiar la contraseña, ver la sesión o salir.
		if u.MustChange && !strings.HasPrefix(r.URL.Path, "/api/auth/") {
			writeErr(w, http.StatusForbidden, "tenés que cambiar la contraseña antes de continuar")
			return
		}
		if info, ok := r.Context().Value(infoKey).(*reqInfo); ok {
			info.userID = u.ID
		}
		next.ServeHTTP(w, r.WithContext(context.WithValue(r.Context(), userKey, u)))
	})
}

func (s *Server) requireAdmin(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if userFrom(r).Role != model.RoleAdmin {
			writeErr(w, http.StatusForbidden, "solo para administradores")
			return
		}
		next.ServeHTTP(w, r)
	})
}

// currentUser valida la cookie. Usa una caché corta para no leer la base en cada pedido.
func (s *Server) currentUser(r *http.Request) (model.User, bool) {
	c, err := r.Cookie(cookieName)
	if err != nil || len(c.Value) < 20 || len(c.Value) > 100 {
		return model.User{}, false
	}
	id := auth.TokenID(c.Value)
	if u, ok := s.cache.get(id, s.now()); ok {
		return u, true
	}
	sess, err := s.store.GetSession(r.Context(), id)
	if err != nil || s.now().After(sess.ExpiresAt) {
		return model.User{}, false
	}
	u, err := s.store.GetUser(r.Context(), sess.UserID)
	if err != nil || u.Disabled {
		return model.User{}, false
	}
	s.cache.put(id, u, minTime(sess.ExpiresAt, s.now().Add(30*time.Second)))
	return u, true
}

func minTime(a, b time.Time) time.Time {
	if a.Before(b) {
		return a
	}
	return b
}

type cachedSession struct {
	u       model.User
	expires time.Time
}

type sessionCache struct {
	mu sync.Mutex
	m  map[string]cachedSession
}

func (c *sessionCache) get(id string, now time.Time) (model.User, bool) {
	c.mu.Lock()
	defer c.mu.Unlock()
	e, ok := c.m[id]
	if !ok || now.After(e.expires) {
		delete(c.m, id)
		return model.User{}, false
	}
	return e.u, true
}

func (c *sessionCache) put(id string, u model.User, exp time.Time) {
	c.mu.Lock()
	defer c.mu.Unlock()
	if len(c.m) > 10000 {
		c.m = map[string]cachedSession{}
	}
	c.m[id] = cachedSession{u, exp}
}

// invalidateUser saca de la caché todas las sesiones de un usuario.
func (c *sessionCache) invalidateUser(userID string) {
	c.mu.Lock()
	defer c.mu.Unlock()
	for k, e := range c.m {
		if e.u.ID == userID {
			delete(c.m, k)
		}
	}
}

// csrfHeader: toda escritura a la API debe traer X-Requested-With con este valor. Un
// formulario de otro sitio no puede agregar cabeceras, y un fetch cross-origin con esa
// cabecera requiere CORS (no habilitado).
const csrfHeader = "gym-tracker"

func csrf(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if strings.HasPrefix(r.URL.Path, "/api/") && r.Method != http.MethodGet && r.Method != http.MethodHead {
			if r.Header.Get("X-Requested-With") != csrfHeader {
				writeErr(w, http.StatusForbidden, "falta la cabecera X-Requested-With")
				return
			}
		}
		next.ServeHTTP(w, r)
	})
}

func securityHeaders(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		h := w.Header()
		h.Set("X-Content-Type-Options", "nosniff")
		h.Set("Referrer-Policy", "no-referrer")
		h.Set("Strict-Transport-Security", "max-age=63072000; includeSubDomains")
		h.Set("Permissions-Policy", "camera=(), microphone=(), geolocation=()")
		h.Set("Cross-Origin-Opener-Policy", "same-origin")
		h.Set("X-Frame-Options", "DENY")
		h.Set("Content-Security-Policy", "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'")
		if strings.HasPrefix(r.URL.Path, "/api/") {
			h.Set("Cache-Control", "no-store")
		}
		next.ServeHTTP(w, r)
	})
}

type recorder struct {
	http.ResponseWriter
	status int
}

func (r *recorder) WriteHeader(c int) { r.status = c; r.ResponseWriter.WriteHeader(c) }

func (s *Server) observe(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		rec := &recorder{ResponseWriter: w, status: 200}
		info := &reqInfo{}
		r = r.WithContext(context.WithValue(r.Context(), infoKey, info))
		next.ServeHTTP(rec, r)
		pattern := r.Pattern
		if pattern == "" || pattern == "/" {
			pattern = r.Method + " (estáticos)"
		}
		d := time.Since(start)
		s.obs.Observe(pattern, rec.status, d)
		if strings.HasPrefix(r.URL.Path, "/api/") && r.URL.Path != "/api/health" {
			s.log.Info("req", "method", r.Method, "route", pattern, "status", rec.status, "ms", d.Milliseconds(), "user", info.userID)
		}
	})
}

// spa sirve archivos estáticos y devuelve index.html para las rutas del frontend.
func spa(dir string) http.Handler {
	fs := http.FileServer(http.Dir(dir))
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		p := filepath.Join(dir, filepath.FromSlash(filepath.Clean("/"+r.URL.Path)))
		if st, err := os.Stat(p); err != nil || st.IsDir() {
			w.Header().Set("Cache-Control", "no-cache")
			http.ServeFile(w, r, filepath.Join(dir, "index.html"))
			return
		}
		if strings.HasPrefix(r.URL.Path, "/assets/") {
			w.Header().Set("Cache-Control", "public, max-age=31536000, immutable")
		}
		fs.ServeHTTP(w, r)
	})
}

// ---- administración

func (s *Server) adminOverview(w http.ResponseWriter, r *http.Request) {
	ctx := r.Context()
	users, err := s.store.ListUsers(ctx)
	if err != nil {
		s.internal(w, r, err)
		return
	}
	audit, err := s.store.ListAudit(ctx, 100)
	if err != nil {
		s.internal(w, r, err)
		return
	}
	if audit == nil {
		audit = []model.AuditEntry{}
	}
	type userStat struct {
		ID       string    `json:"id"`
		Username string    `json:"username"`
		Items    int       `json:"items"`
		LastSync time.Time `json:"last_sync,omitzero"`
	}
	stats := []userStat{}
	active := 0
	for _, u := range users {
		n, err := s.store.CountItems(ctx, u.ID)
		if err != nil {
			s.internal(w, r, err)
			return
		}
		stats = append(stats, userStat{u.ID, u.Username, n, u.LastSync})
		if !u.Disabled && s.now().Sub(u.LastSync) < 30*24*time.Hour {
			active++
		}
	}
	writeJSON(w, 200, map[string]any{
		"app": s.obs.Summary(), "users": len(users), "active_users_30d": active, "user_stats": stats,
		"max_items": s.cfg.MaxItems, "audit": audit, "version": s.cfg.Version,
	})
}

// prometheus: requiere sesión de administrador o Authorization: Bearer METRICS_TOKEN.
func (s *Server) prometheus(w http.ResponseWriter, r *http.Request) {
	allowed := false
	if tok := s.cfg.MetricsToken; tok != "" {
		got := strings.TrimPrefix(r.Header.Get("Authorization"), "Bearer ")
		allowed = subtle.ConstantTimeCompare([]byte(got), []byte(tok)) == 1
	}
	if !allowed {
		if u, ok := s.currentUser(r); ok && u.Role == model.RoleAdmin {
			allowed = true
		}
	}
	if !allowed {
		writeErr(w, 401, "no autorizado")
		return
	}
	w.Header().Set("Content-Type", "text/plain; version=0.0.4")
	s.obs.WritePrometheus(w)
}

// ---- helpers

func writeJSON(w http.ResponseWriter, code int, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(code)
	_ = json.NewEncoder(w).Encode(v)
}

func writeErr(w http.ResponseWriter, code int, msg string) {
	writeJSON(w, code, map[string]string{"error": msg})
}

func (s *Server) internal(w http.ResponseWriter, r *http.Request, err error) {
	s.log.Error("error interno", "route", r.Pattern, "err", err)
	writeErr(w, 500, "error interno")
}

func readJSON(w http.ResponseWriter, r *http.Request, v any, maxBytes int64) bool {
	dec := json.NewDecoder(http.MaxBytesReader(w, r.Body, maxBytes))
	dec.DisallowUnknownFields()
	if err := dec.Decode(v); err != nil {
		writeErr(w, 400, "JSON inválido: "+err.Error())
		return false
	}
	return true
}

func clientIP(r *http.Request) string {
	if xff := r.Header.Get("X-Forwarded-For"); xff != "" {
		parts := strings.Split(xff, ",")
		return strings.TrimSpace(parts[len(parts)-1])
	}
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return host
}

func (s *Server) audit(r *http.Request, action, target string) {
	u := userFrom(r)
	e := model.AuditEntry{Time: s.now().UTC(), UserID: u.ID, Username: u.Username, Action: action, Target: target, IP: clientIP(r)}
	if err := s.store.AddAudit(context.WithoutCancel(r.Context()), e); err != nil {
		s.log.Warn("auditoría", "err", err)
	}
}

func clip(s string, n int) string {
	s = strings.TrimSpace(s)
	if r := []rune(s); len(r) > n {
		return string(r[:n])
	}
	return s
}
