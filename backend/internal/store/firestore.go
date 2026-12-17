package store

import (
	"context"
	"errors"
	"strings"

	"cloud.google.com/go/firestore"
	"google.golang.org/api/iterator"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"

	"github.com/facundogirardi/gym-tracker/internal/model"
)

// Colecciones. Los ítems de cada usuario van en la subcolección users/{id}/items: así la
// consulta "cambios después de Seq N" usa solo el índice automático de un campo.
const (
	colUsers     = "users"
	colUsernames = "usernames"
	colSessions  = "sessions"
	colItems     = "items"
	colAudit     = "audit"
)

// Firestore persiste en Firestore (modo nativo), en una base propia de la app.
type Firestore struct {
	c *firestore.Client
}

// NewFirestore conecta con la base indicada (vacía = (default)).
func NewFirestore(ctx context.Context, projectID, databaseID string) (*Firestore, error) {
	if databaseID == "" {
		databaseID = firestore.DefaultDatabaseID
	}
	c, err := firestore.NewClientWithDatabase(ctx, projectID, databaseID)
	if err != nil {
		return nil, err
	}
	return &Firestore{c: c}, nil
}

func (s *Firestore) Close() error { return s.c.Close() }

func notFound(err error) bool { return status.Code(err) == codes.NotFound }

func get[T any](ctx context.Context, c *firestore.Client, col, id string, setID func(*T, string)) (T, error) {
	var v T
	d, err := c.Collection(col).Doc(id).Get(ctx)
	if notFound(err) {
		return v, ErrNotFound
	}
	if err != nil {
		return v, err
	}
	if err := d.DataTo(&v); err != nil {
		return v, err
	}
	setID(&v, d.Ref.ID)
	return v, nil
}

func all[T any](it *firestore.DocumentIterator, setID func(*T, string)) ([]T, error) {
	defer it.Stop()
	var out []T
	for {
		d, err := it.Next()
		if errors.Is(err, iterator.Done) {
			return out, nil
		}
		if err != nil {
			return nil, err
		}
		var v T
		if err := d.DataTo(&v); err != nil {
			return nil, err
		}
		setID(&v, d.Ref.ID)
		out = append(out, v)
	}
}

func setUserID(u *model.User, id string)        { u.ID = id }
func setSessionID(x *model.Session, id string)  { x.ID = id }
func setAuditID(a *model.AuditEntry, id string) { a.ID = id }
func noID(*model.Item, string)                  {}

// ---- usuarios

func (s *Firestore) CountUsers(ctx context.Context) (int, error) {
	res, err := s.c.Collection(colUsers).NewAggregationQuery().WithCount("n").Get(ctx)
	if err != nil {
		return 0, err
	}
	return int(aggInt(res["n"])), nil
}

func (s *Firestore) ListUsers(ctx context.Context) ([]model.User, error) {
	return all(s.c.Collection(colUsers).OrderBy("username", firestore.Asc).Documents(ctx), setUserID)
}

func (s *Firestore) GetUser(ctx context.Context, id string) (model.User, error) {
	return get(ctx, s.c, colUsers, id, setUserID)
}

func (s *Firestore) GetUserByUsername(ctx context.Context, username string) (model.User, error) {
	us, err := all(s.c.Collection(colUsers).Where("username", "==", strings.ToLower(username)).Limit(1).Documents(ctx), setUserID)
	if err != nil {
		return model.User{}, err
	}
	if len(us) == 0 {
		return model.User{}, ErrNotFound
	}
	return us[0], nil
}

func (s *Firestore) CreateUser(ctx context.Context, u model.User) (model.User, error) {
	u.Username = strings.ToLower(u.Username)
	u.ID, u.CreatedAt = NewID(), now()
	// Unicidad del username: un documento índice con ID = username, creado en la misma transacción.
	err := s.c.RunTransaction(ctx, func(_ context.Context, tx *firestore.Transaction) error {
		if err := tx.Create(s.c.Collection(colUsernames).Doc(u.Username), map[string]string{"user_id": u.ID}); err != nil {
			return err
		}
		return tx.Create(s.c.Collection(colUsers).Doc(u.ID), u)
	})
	if status.Code(err) == codes.AlreadyExists {
		return u, ErrConflict
	}
	return u, err
}

func (s *Firestore) UpdateUser(ctx context.Context, u model.User) error {
	_, err := s.c.Collection(colUsers).Doc(u.ID).Set(ctx, u)
	return err
}

func (s *Firestore) DeleteUser(ctx context.Context, id string) error {
	u, err := s.GetUser(ctx, id)
	if err != nil {
		return err
	}
	if err := s.DeleteUserSessions(ctx, id); err != nil {
		return err
	}
	if err := s.deleteWhere(ctx, s.items(id).Query); err != nil {
		return err
	}
	if _, err := s.c.Collection(colUsernames).Doc(u.Username).Delete(ctx); err != nil {
		return err
	}
	_, err = s.c.Collection(colUsers).Doc(id).Delete(ctx)
	return err
}

// ---- sesiones

func (s *Firestore) CreateSession(ctx context.Context, x model.Session) error {
	_, err := s.c.Collection(colSessions).Doc(x.ID).Set(ctx, x)
	return err
}

func (s *Firestore) GetSession(ctx context.Context, id string) (model.Session, error) {
	return get(ctx, s.c, colSessions, id, setSessionID)
}

func (s *Firestore) DeleteSession(ctx context.Context, id string) error {
	_, err := s.c.Collection(colSessions).Doc(id).Delete(ctx)
	return err
}

func (s *Firestore) DeleteUserSessions(ctx context.Context, userID string) error {
	return s.deleteWhere(ctx, s.c.Collection(colSessions).Where("user_id", "==", userID))
}

// deleteWhere borra todos los documentos de una consulta en lotes.
func (s *Firestore) deleteWhere(ctx context.Context, q firestore.Query) error {
	for {
		docs, err := q.Limit(400).Documents(ctx).GetAll()
		if err != nil {
			return err
		}
		if len(docs) == 0 {
			return nil
		}
		bw := s.c.BulkWriter(ctx)
		for _, d := range docs {
			if _, err := bw.Delete(d.Ref); err != nil {
				return err
			}
		}
		bw.End()
	}
}

// ---- ítems

func (s *Firestore) items(userID string) *firestore.CollectionRef {
	return s.c.Collection(colUsers).Doc(userID).Collection(colItems)
}

func (s *Firestore) GetItems(ctx context.Context, userID string, keys []string) (map[string]model.Item, error) {
	out := map[string]model.Item{}
	if len(keys) == 0 {
		return out, nil
	}
	refs := make([]*firestore.DocumentRef, len(keys))
	for i, k := range keys {
		refs[i] = s.items(userID).Doc(k)
	}
	docs, err := s.c.GetAll(ctx, refs)
	if err != nil {
		return nil, err
	}
	for _, d := range docs {
		if !d.Exists() {
			continue
		}
		var it model.Item
		if err := d.DataTo(&it); err != nil {
			return nil, err
		}
		out[it.Key()] = it
	}
	return out, nil
}

func (s *Firestore) PutItems(ctx context.Context, userID string, items []model.Item) error {
	if len(items) == 0 {
		return nil
	}
	bw := s.c.BulkWriter(ctx)
	jobs := make([]*firestore.BulkWriterJob, 0, len(items))
	for _, it := range items {
		it.UserID = userID
		j, err := bw.Set(s.items(userID).Doc(it.Key()), it)
		if err != nil {
			bw.End()
			return err
		}
		jobs = append(jobs, j)
	}
	bw.End()
	for _, j := range jobs {
		if _, err := j.Results(); err != nil {
			return err
		}
	}
	return nil
}

func (s *Firestore) ItemsSince(ctx context.Context, userID string, since int64, limit int) ([]model.Item, error) {
	q := s.items(userID).Where("seq", ">", since).OrderBy("seq", firestore.Asc).Limit(limit)
	return all(q.Documents(ctx), noID)
}

func (s *Firestore) CountItems(ctx context.Context, userID string) (int, error) {
	res, err := s.items(userID).NewAggregationQuery().WithCount("n").Get(ctx)
	if err != nil {
		return 0, err
	}
	return int(aggInt(res["n"])), nil
}

// ---- auditoría

func (s *Firestore) AddAudit(ctx context.Context, e model.AuditEntry) error {
	e.ID = NewID()
	_, err := s.c.Collection(colAudit).Doc(e.ID).Set(ctx, e)
	return err
}

func (s *Firestore) ListAudit(ctx context.Context, limit int) ([]model.AuditEntry, error) {
	return all(s.c.Collection(colAudit).OrderBy("time", firestore.Desc).Limit(limit).Documents(ctx), setAuditID)
}

// aggInt lee un resultado de agregación (int64 o *firestorepb.Value).
func aggInt(v any) int64 {
	switch x := v.(type) {
	case int64:
		return x
	case float64:
		return int64(x)
	case interface{ GetIntegerValue() int64 }:
		return x.GetIntegerValue()
	}
	return 0
}
