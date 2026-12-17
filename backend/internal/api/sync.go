package api

import (
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"slices"
	"time"

	"github.com/facundogirardi/gym-tracker/internal/catalog"
	"github.com/facundogirardi/gym-tracker/internal/model"
)

// Sincronización: un solo pedido sube los cambios hechos en el dispositivo (también los
// hechos sin conexión) y baja los que hay en el servidor después del cursor del cliente.
//
//	POST /api/sync {"since": 0, "changes": [{"kind","id","updated_at","deleted","data"}]}
//	→ {"changes": [...], "cursor": N, "more": false, "rejected": [...], "server_time": ms}
//
// Conflictos: gana la versión con updated_at más nuevo (reloj del dispositivo que la editó).
// Si el servidor ya tenía una más nueva, la manda en "changes" para que el cliente la tome.

const (
	maxChanges  = 500     // por pedido
	maxSyncBody = 8 << 20 // 8 MB
	pageSize    = 1000    // ítems por respuesta; con more=true el cliente vuelve a pedir
)

type changeIn struct {
	Kind      string          `json:"kind"`
	ID        string          `json:"id"`
	UpdatedAt int64           `json:"updated_at"`
	Deleted   bool            `json:"deleted"`
	Data      json.RawMessage `json:"data"`
}

type changeOut struct {
	Kind      string          `json:"kind"`
	ID        string          `json:"id"`
	UpdatedAt int64           `json:"updated_at"`
	Deleted   bool            `json:"deleted"`
	Data      json.RawMessage `json:"data,omitempty"`
	Seq       int64           `json:"seq"`
}

type rejected struct {
	Kind  string `json:"kind"`
	ID    string `json:"id"`
	Error string `json:"error"`
}

func toOut(it model.Item) changeOut {
	c := changeOut{Kind: it.Kind, ID: it.ID, UpdatedAt: it.UpdatedAt, Deleted: it.Deleted, Seq: it.Seq}
	if !it.Deleted && it.Data != "" {
		c.Data = json.RawMessage(it.Data)
	}
	return c
}

func (s *Server) catalog(w http.ResponseWriter, _ *http.Request) {
	writeJSON(w, 200, catalog.All)
}

func (s *Server) sync(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Since   int64      `json:"since"`
		Changes []changeIn `json:"changes"`
	}
	if !readJSON(w, r, &in, maxSyncBody) {
		return
	}
	if len(in.Changes) > maxChanges {
		writeErr(w, 400, fmt.Sprintf("demasiados cambios en un pedido (máximo %d)", maxChanges))
		return
	}
	u := userFrom(r)
	ctx := r.Context()
	nowMs := s.now().UnixMilli()
	var rej []rejected
	var echo []model.Item // versiones del servidor más nuevas que las que mandó el cliente

	// 1) Validar y normalizar lo que llegó. Si el mismo ítem viene dos veces, queda el más nuevo.
	incoming := map[string]model.Item{}
	for _, c := range in.Changes {
		fail := func(msg string) { rej = append(rej, rejected{c.Kind, c.ID, msg}) }
		switch {
		case !slices.Contains(model.Kinds, c.Kind):
			fail("tipo inválido")
			continue
		case !itemIDRE.MatchString(c.ID):
			fail("id inválido")
			continue
		case c.UpdatedAt <= 0 || c.UpdatedAt > nowMs+24*3600*1000:
			// Un reloj muy adelantado ganaría todos los conflictos para siempre.
			fail("fecha de modificación inválida: revisá la hora del dispositivo")
			continue
		}
		it := model.Item{Kind: c.Kind, ID: c.ID, UpdatedAt: c.UpdatedAt, Deleted: c.Deleted}
		if !c.Deleted {
			data, err := normalize(c.Kind, c.Data)
			if err != nil {
				fail(err.Error())
				continue
			}
			it.Data = data
		}
		if prev, ok := incoming[it.Key()]; !ok || it.UpdatedAt >= prev.UpdatedAt {
			incoming[it.Key()] = it
		}
	}

	// 2) Guardar, en orden: ver seqMu.
	if len(incoming) > 0 {
		s.seqMu.Lock()
		err := func() error {
			keys := make([]string, 0, len(incoming))
			for k := range incoming {
				keys = append(keys, k)
			}
			slices.Sort(keys)
			existing, err := s.store.GetItems(ctx, u.ID, keys)
			if err != nil {
				return err
			}
			newCount := 0
			for _, k := range keys {
				if _, ok := existing[k]; !ok {
					newCount++
				}
			}
			if newCount > 0 {
				n, err := s.store.CountItems(ctx, u.ID)
				if err != nil {
					return err
				}
				if n+newCount > s.cfg.MaxItems {
					return errLimit
				}
			}
			var toPut []model.Item
			for _, k := range keys {
				it := incoming[k]
				if old, ok := existing[k]; ok {
					if old.UpdatedAt > it.UpdatedAt {
						echo = append(echo, old)
						continue
					}
					if old.UpdatedAt == it.UpdatedAt && old.Deleted == it.Deleted && old.Data == it.Data {
						continue // reintento de algo ya guardado
					}
				}
				s.lastSeq = max(s.now().UnixMilli(), s.lastSeq+1)
				it.Seq = s.lastSeq
				toPut = append(toPut, it)
			}
			return s.store.PutItems(ctx, u.ID, toPut)
		}()
		s.seqMu.Unlock()
		if errors.Is(err, errLimit) {
			writeErr(w, 413, fmt.Sprintf("llegaste al máximo de %d registros por usuario", s.cfg.MaxItems))
			return
		}
		if err != nil {
			s.internal(w, r, err)
			return
		}
	}

	// 3) Bajar lo que cambió después del cursor del cliente.
	items, err := s.store.ItemsSince(ctx, u.ID, max(in.Since, 0), pageSize)
	if err != nil {
		s.internal(w, r, err)
		return
	}
	out := make([]changeOut, 0, len(items)+len(echo))
	seen := map[string]bool{}
	cursor := max(in.Since, 0)
	for _, it := range items {
		out = append(out, toOut(it))
		seen[it.Key()] = true
		cursor = max(cursor, it.Seq)
	}
	for _, it := range echo {
		if !seen[it.Key()] {
			out = append(out, toOut(it))
		}
	}
	if rej == nil {
		rej = []rejected{}
	}

	if len(in.Changes) > 0 || in.Since == 0 {
		s.obs.Event("sync_changes_in", int64(len(in.Changes)))
		if u2, err := s.store.GetUser(ctx, u.ID); err == nil && s.now().Sub(u2.LastSync) > time.Minute {
			u2.LastSync = s.now().UTC()
			_ = s.store.UpdateUser(ctx, u2)
		}
	}
	s.obs.Event("sync", 1)
	writeJSON(w, 200, map[string]any{
		"changes": out, "cursor": cursor, "more": len(items) == pageSize,
		"rejected": rej, "server_time": s.now().UnixMilli(),
	})
}

var errLimit = errors.New("límite de ítems")
