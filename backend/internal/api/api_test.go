package api

import (
	"bytes"
	"encoding/json"
	"io"
	"log/slog"
	"net/http"
	"net/http/cookiejar"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/facundogirardi/gym-tracker/internal/store"
)

type client struct {
	t   *testing.T
	url string
	h   *http.Client
}

func newServer(t *testing.T, cfg Config) (*httptest.Server, *Server, *client) {
	t.Helper()
	st, _ := store.NewMemory("")
	cfg.Version = "test"
	s := New(cfg, st, slog.New(slog.NewTextHandler(io.Discard, nil)))
	if err := s.Bootstrap(t.Context(), "admin", "Clave-inicial-1"); err != nil {
		t.Fatal(err)
	}
	ts := httptest.NewServer(s.Handler())
	t.Cleanup(ts.Close)
	// El admin inicial arranca con clave temporal: hasta cambiarla no puede operar.
	c := login(t, ts.URL, "admin", "Clave-inicial-1")
	c.do("POST", "/api/sync", map[string]any{"since": 0}, 403)
	c.do("POST", "/api/auth/password", map[string]string{"current": "Clave-inicial-1", "new": "Raiz-segura-123"}, 200)
	return ts, s, c
}

func login(t *testing.T, url, user, pass string) *client {
	t.Helper()
	jar, _ := cookiejar.New(nil)
	c := &client{t: t, url: url, h: &http.Client{Jar: jar}}
	c.do("POST", "/api/auth/login", map[string]any{"username": user, "password": pass}, 200)
	return c
}

func (c *client) do(method, path string, body any, want int) map[string]any {
	c.t.Helper()
	var rd io.Reader
	if body != nil {
		j, _ := json.Marshal(body)
		rd = bytes.NewReader(j)
	}
	req, _ := http.NewRequest(method, c.url+path, rd)
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Requested-With", "gym-tracker")
	resp, err := c.h.Do(req)
	if err != nil {
		c.t.Fatal(err)
	}
	defer resp.Body.Close()
	raw, _ := io.ReadAll(resp.Body)
	if resp.StatusCode != want {
		c.t.Fatalf("%s %s: status %d, quiero %d: %s", method, path, resp.StatusCode, want, raw)
	}
	var out map[string]any
	if len(raw) > 0 && raw[0] == '{' {
		_ = json.Unmarshal(raw, &out)
	}
	return out
}

type syncResp struct {
	Changes []struct {
		Kind      string          `json:"kind"`
		ID        string          `json:"id"`
		UpdatedAt int64           `json:"updated_at"`
		Deleted   bool            `json:"deleted"`
		Data      json.RawMessage `json:"data"`
		Seq       int64           `json:"seq"`
	} `json:"changes"`
	Cursor   int64 `json:"cursor"`
	More     bool  `json:"more"`
	Rejected []struct {
		ID    string `json:"id"`
		Error string `json:"error"`
	} `json:"rejected"`
}

func (c *client) sync(since int64, changes ...map[string]any) syncResp {
	c.t.Helper()
	if changes == nil {
		changes = []map[string]any{}
	}
	m := c.do("POST", "/api/sync", map[string]any{"since": since, "changes": changes}, 200)
	b, _ := json.Marshal(m)
	var r syncResp
	_ = json.Unmarshal(b, &r)
	return r
}

func workout(id string, updated int64, weight float64) map[string]any {
	return map[string]any{
		"kind": "workout", "id": id, "updated_at": updated,
		"data": map[string]any{
			"date": "2026-12-17", "started_at": 1, "ended_at": 2, "routine_id": "", "day_name": "Día A", "name": "", "notes": "",
			"exercises": []any{map[string]any{"exercise_id": "b-press-banca", "notes": "", "rest_sec": 90,
				"sets": []any{map[string]any{"reps": 8, "weight": weight, "done": true, "warmup": false}}}},
		},
	}
}

func now() int64 { return time.Now().UnixMilli() }

func TestSyncRoundTripAndConflicts(t *testing.T) {
	_, _, c := newServer(t, Config{})

	t0 := now() - 10000
	r := c.sync(0, workout("w-000001", t0, 80))
	if len(r.Rejected) != 0 || len(r.Changes) != 1 || r.Cursor == 0 {
		t.Fatalf("primer sync: %+v", r)
	}
	cur := r.Cursor

	// Nada nuevo después del cursor.
	if r := c.sync(cur); len(r.Changes) != 0 || r.Cursor != cur {
		t.Fatalf("sin cambios: %+v", r)
	}

	// Otro dispositivo (misma cuenta) edita después: gana.
	r = c.sync(cur, workout("w-000001", t0+5000, 85))
	if len(r.Changes) != 1 || !bytes.Contains(r.Changes[0].Data, []byte(`"weight":85`)) {
		t.Fatalf("edición más nueva: %+v", r)
	}
	cur = r.Cursor

	// Una edición vieja (hecha sin conexión antes) no pisa: el servidor devuelve la suya.
	r = c.sync(cur, workout("w-000001", t0+1000, 70))
	if len(r.Changes) != 1 || !bytes.Contains(r.Changes[0].Data, []byte(`"weight":85`)) {
		t.Fatalf("conflicto: %+v", r)
	}

	// Borrado: se sincroniza sin datos.
	r = c.sync(cur, map[string]any{"kind": "workout", "id": "w-000001", "updated_at": t0 + 9000, "deleted": true})
	if len(r.Changes) != 1 || !r.Changes[0].Deleted || len(r.Changes[0].Data) != 0 {
		t.Fatalf("borrado: %+v", r)
	}

	// Un dispositivo nuevo (since=0) recibe todo.
	if r := c.sync(0); len(r.Changes) != 1 || !r.Changes[0].Deleted {
		t.Fatalf("desde cero: %+v", r)
	}
}

func TestSyncValidation(t *testing.T) {
	_, _, c := newServer(t, Config{})
	r := c.sync(0,
		map[string]any{"kind": "nada", "id": "abcdef12", "updated_at": now(), "data": map[string]any{}},
		map[string]any{"kind": "workout", "id": "x", "updated_at": now(), "data": map[string]any{}},
		map[string]any{"kind": "workout", "id": "w-bad-date", "updated_at": now(), "data": map[string]any{"date": "17/12/2026"}},
		map[string]any{"kind": "exercise", "id": "e-unknown", "updated_at": now(), "data": map[string]any{"name": "X", "hack": 1}},
		map[string]any{"kind": "exercise", "id": "e-future", "updated_at": now() + 7*24*3600*1000, "data": map[string]any{"name": "X"}},
		// Válidos: se normalizan (grupo muscular desconocido → otro; medida inválida se descarta).
		map[string]any{"kind": "exercise", "id": "e-ok-0001", "updated_at": now(), "data": map[string]any{"name": "  Remo Pendlay ", "muscle": "inventado", "equipment": "barra"}},
		map[string]any{"kind": "measurement", "id": "m-ok-0001", "updated_at": now(), "data": map[string]any{"date": "2026-12-01", "values": map[string]any{"peso": 81.25, "grasa": 900, "otra": 3}}},
	)
	if len(r.Rejected) != 5 {
		t.Fatalf("rechazados: %+v", r.Rejected)
	}
	if len(r.Changes) != 2 {
		t.Fatalf("aceptados: %+v", r.Changes)
	}
	for _, ch := range r.Changes {
		switch ch.ID {
		case "e-ok-0001":
			if !bytes.Contains(ch.Data, []byte(`"muscle":"otro"`)) || !bytes.Contains(ch.Data, []byte(`"name":"Remo Pendlay"`)) {
				t.Fatalf("ejercicio normalizado: %s", ch.Data)
			}
		case "m-ok-0001":
			if !bytes.Contains(ch.Data, []byte(`"values":{"peso":81.25}`)) {
				t.Fatalf("medida normalizada: %s", ch.Data)
			}
		}
	}
}

func TestUsersAreIsolatedAndLimit(t *testing.T) {
	ts, _, admin := newServer(t, Config{MaxItems: 2})
	admin.do("POST", "/api/users", map[string]any{"username": "juan", "display_name": "Juan", "password": "Temporal-123", "role": "member"}, 201)
	juan := login(t, ts.URL, "juan", "Temporal-123")
	juan.do("POST", "/api/auth/password", map[string]string{"current": "Temporal-123", "new": "Socio-propia-456"}, 200)

	admin.sync(0, workout("w-admin-1", now(), 100))
	if r := juan.sync(0); len(r.Changes) != 0 {
		t.Fatalf("juan ve datos del admin: %+v", r)
	}
	// Un miembro no administra usuarios.
	juan.do("GET", "/api/users", nil, 403)

	// Límite por usuario: 2 ítems.
	juan.sync(0, workout("w-juan-01", now(), 50), workout("w-juan-02", now(), 50))
	juan.do("POST", "/api/sync", map[string]any{"since": 0, "changes": []any{workout("w-juan-03", now(), 50)}}, 413)
	// Editar uno existente sigue funcionando.
	if r := juan.sync(0, workout("w-juan-01", now()+1, 55)); len(r.Rejected) != 0 {
		t.Fatalf("edición con límite: %+v", r)
	}
}

func TestAuthAndCSRF(t *testing.T) {
	ts, _, _ := newServer(t, Config{})
	anon := &client{t: t, url: ts.URL, h: http.DefaultClient}
	anon.do("POST", "/api/sync", map[string]any{"since": 0}, 401)
	anon.do("GET", "/api/catalog", nil, 401)
	anon.do("GET", "/api/health", nil, 200)
	anon.do("POST", "/api/auth/login", map[string]any{"username": "admin", "password": "mala-clave-1"}, 401)

	c := login(t, ts.URL, "admin", "Raiz-segura-123")
	req, _ := http.NewRequest("POST", ts.URL+"/api/sync", bytes.NewReader([]byte(`{"since":0}`)))
	resp, err := c.h.Do(req) // sin X-Requested-With
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != 403 {
		t.Fatalf("sin cabecera CSRF: %d", resp.StatusCode)
	}

	resp, err = c.h.Get(ts.URL + "/api/catalog")
	if err != nil {
		t.Fatal(err)
	}
	var cat []map[string]string
	_ = json.NewDecoder(resp.Body).Decode(&cat)
	resp.Body.Close()
	if len(cat) < 50 || cat[0]["id"] != "b-press-banca" {
		t.Fatalf("catálogo: %d", len(cat))
	}
}

func TestPaging(t *testing.T) {
	_, _, c := newServer(t, Config{})
	var batch []map[string]any
	for i := range 450 {
		batch = append(batch, map[string]any{"kind": "measurement", "id": "m-" + pad(i), "updated_at": now(),
			"data": map[string]any{"date": "2026-01-01", "values": map[string]any{"peso": 80}}})
	}
	c.sync(0, batch...)
	c.sync(0, batch[:0]...)
	got, since, pages := 0, int64(0), 0
	for {
		r := c.sync(since)
		got += len(r.Changes)
		since = r.Cursor
		pages++
		if !r.More {
			break
		}
	}
	if got != 450 || pages != 1 {
		t.Fatalf("paginado: %d ítems en %d páginas", got, pages)
	}
}

func pad(i int) string {
	s := "000000" + string(rune('0'+i/100)) + string(rune('0'+i/10%10)) + string(rune('0'+i%10))
	return s[len(s)-6:]
}
