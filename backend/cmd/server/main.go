// Comando server: API de gym-tracker y servidor del frontend.
//
// Variables de entorno:
//
//	PORT                 puerto HTTP (8080)
//	STORAGE              local (por defecto) o gcp
//	DATA_DIR             local: carpeta para la base (./data)
//	GCP_PROJECT          gcp: proyecto de Firestore
//	FIRESTORE_DATABASE   gcp: base de Firestore (gym-tracker)
//	ADMIN_USERNAME       crea el primer administrador si no hay usuarios
//	ADMIN_PASSWORD       contraseña de ese administrador (en GCP, desde Secret Manager)
//	METRICS_TOKEN        token opcional para /metrics (Prometheus)
//	STATIC_DIR           frontend compilado (./static en el contenedor)
//	SECURE_COOKIES       true detrás de HTTPS (por defecto true si STORAGE=gcp)
//	MAX_ITEMS            registros por usuario (20000)
package main

import (
	"context"
	"errors"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strconv"
	"syscall"
	"time"

	"github.com/facundogirardi/gym-tracker/internal/api"
	"github.com/facundogirardi/gym-tracker/internal/store"
)

var version = "dev"

func main() {
	log := slog.New(slog.NewJSONHandler(os.Stderr, nil))
	if err := run(log); err != nil {
		log.Error("fin", "err", err)
		os.Exit(1)
	}
}

func run(log *slog.Logger) error {
	ctx := context.Background()
	var st store.Store
	secureDefault := false
	switch env("STORAGE", "local") {
	case "gcp":
		project := os.Getenv("GCP_PROJECT")
		if project == "" {
			return errors.New("STORAGE=gcp requiere GCP_PROJECT")
		}
		fs, err := store.NewFirestore(ctx, project, env("FIRESTORE_DATABASE", "gym-tracker"))
		if err != nil {
			return err
		}
		defer func() { _ = fs.Close() }()
		st, secureDefault = fs, true
	case "local":
		dir := env("DATA_DIR", "data")
		m, err := store.NewMemory(filepath.Join(dir, "gym-tracker.db"))
		if err != nil {
			return err
		}
		st = m
		log.Info("almacenamiento local", "dir", dir)
	default:
		return errors.New("STORAGE debe ser local o gcp")
	}

	srv := api.New(api.Config{
		StaticDir:     os.Getenv("STATIC_DIR"),
		SecureCookies: envBool("SECURE_COOKIES", secureDefault),
		MetricsToken:  os.Getenv("METRICS_TOKEN"),
		MaxItems:      int(envInt("MAX_ITEMS", 20000)),
		Version:       version,
	}, st, log)
	if err := srv.Bootstrap(ctx, os.Getenv("ADMIN_USERNAME"), os.Getenv("ADMIN_PASSWORD")); err != nil {
		return err
	}

	addr := ":" + env("PORT", "8080")
	hs := &http.Server{Addr: addr, Handler: srv.Handler(), ReadHeaderTimeout: 10 * time.Second, ReadTimeout: time.Minute, WriteTimeout: time.Minute}
	sig, stop := signal.NotifyContext(ctx, os.Interrupt, syscall.SIGTERM)
	defer stop()
	go func() {
		<-sig.Done()
		sh, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		_ = hs.Shutdown(sh)
	}()
	log.Info("escuchando", "addr", addr, "version", version)
	if err := hs.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
		return err
	}
	return nil
}

func env(k, def string) string {
	if v := os.Getenv(k); v != "" {
		return v
	}
	return def
}

func envBool(k string, def bool) bool {
	if v, err := strconv.ParseBool(os.Getenv(k)); err == nil {
		return v
	}
	return def
}

func envInt(k string, def int64) int64 {
	if v, err := strconv.ParseInt(os.Getenv(k), 10, 64); err == nil && v > 0 {
		return v
	}
	return def
}
