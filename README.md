# Gym Tracker

Rutinas, registro de entrenamientos, progreso y medidas corporales. Web + app Android, para
varios usuarios (cada uno ve solo sus datos). La app Android funciona **sin conexión**: guarda
todo en el teléfono y sincroniza cuando vuelve la señal.

| Parte | Tecnología |
|---|---|
| Backend | Go (`backend/`): API REST, sesiones con cookie, argon2id, Firestore |
| Web | React + TypeScript (`frontend/`), servida por el mismo backend |
| Android | Kotlin + Jetpack Compose (`android/`), APK publicado en GitHub Releases |
| Infra | Cloud Run (1 instancia máx., escala a cero) + Firestore base `gym-tracker` |

## Funciones

- **Ejercicios**: catálogo de ~85 ejercicios por grupo muscular, más ejercicios propios.
- **Rutinas**: días (Día A, B…) con ejercicios, series, repeticiones, peso sugerido y descanso.
- **Entrenar**: se arranca desde un día de rutina (con los pesos de la última vez) o libre;
  se marcan las series hechas, temporizador de descanso con aviso, series de aproximación.
- **Progreso**: 1RM estimado (Epley), peso máximo y volumen por ejercicio, volumen semanal,
  récords personales, racha de semanas.
- **Medidas**: peso, % grasa y perímetros, con gráficos.
- **Administración** (web): alta de usuarios con clave temporal, estado y auditoría.

## Sincronización

Cada rutina, entrenamiento, medida o ejercicio propio es un *ítem* con ID generado en el
dispositivo y `updated_at`. `POST /api/sync` sube los cambios pendientes y baja lo que cambió
después del cursor del cliente. Si dos dispositivos editan lo mismo, gana la edición más nueva.
Los borrados también se sincronizan.

## Desarrollo local

```bash
cd backend && ADMIN_USERNAME=admin ADMIN_PASSWORD=Clave-local-123 go run ./cmd/server   # :8080, datos en ./data
cd frontend && npm install && npm run dev                                               # :5173
```

Tests: `cd backend && go test ./...`

## Despliegue

Una vez: `./deploy/setup-gcp.sh <PROJECT_ID>` (crea la base Firestore `gym`, secretos, cuenta de
servicio con acceso solo a esa base, y carga las variables en GitHub). Después, cada push a
`main` que pasa la CI se despliega solo. La clave inicial del admin:

```bash
gcloud secrets versions access latest --secret gym-tracker-admin-password --project <PROJECT_ID>
```

APK: `https://github.com/facundogirardi/gym-tracker/releases/latest/download/gym-tracker.apk`
