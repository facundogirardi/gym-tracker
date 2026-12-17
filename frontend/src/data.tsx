// Datos del usuario y sincronización con el servidor.
//
// Todo se guarda primero en el navegador (localStorage) y después se sube con POST /api/sync:
// si se corta internet en el gimnasio no se pierde nada, y al volver la conexión se sube solo.
// Es el mismo protocolo que usa la app Android.
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import { api, ApiError } from "./api";
import type {
  CatalogExercise, Exercise, ExerciseData, Item, Kind, MeasurementData, RoutineData, WorkoutData,
} from "./types";

interface Stored {
  cursor: number;
  items: Record<string, Item>;
  pending: Record<string, Item>;
}

interface SyncResponse {
  changes: Item[];
  cursor: number;
  more: boolean;
  rejected: { kind: Kind; id: string; error: string }[];
}

export type SyncState = "ok" | "syncing" | "offline" | "error";

const key = (kind: string, id: string) => `${kind}:${id}`;
const storageKey = (userId: string) => `gt:data:${userId}`;
const CATALOG_KEY = "gt:catalog";

function load(userId: string): Stored {
  try {
    const raw = localStorage.getItem(storageKey(userId));
    if (raw) return JSON.parse(raw) as Stored;
  } catch {
    /* datos corruptos: se vuelve a bajar todo */
  }
  return { cursor: 0, items: {}, pending: {} };
}

interface DataCtx {
  ready: boolean;
  state: SyncState;
  lastError: string;
  pendingCount: number;
  exercises: Exercise[];
  exerciseById: (id: string) => Exercise;
  routines: Item<RoutineData>[];
  workouts: Item<WorkoutData>[]; // terminados, del más nuevo al más viejo
  active: Item<WorkoutData> | null; // entrenamiento en curso
  measurements: Item<MeasurementData>[]; // del más nuevo al más viejo
  save: <T>(kind: Kind, id: string, data: T) => void;
  remove: (kind: Kind, id: string) => void;
  syncNow: () => Promise<void>;
  resetAndResync: () => Promise<void>;
}

const Ctx = createContext<DataCtx | null>(null);
export const useData = () => useContext(Ctx)!;

export function DataProvider({ userId, onRejected, children }: { userId: string; onRejected: (msg: string) => void; children: React.ReactNode }) {
  const store = useRef<Stored>(load(userId));
  const [version, setVersion] = useState(0); // se incrementa en cada cambio para re-renderizar
  const [catalog, setCatalog] = useState<CatalogExercise[]>(() => {
    try {
      return JSON.parse(localStorage.getItem(CATALOG_KEY) ?? "[]");
    } catch {
      return [];
    }
  });
  const [state, setState] = useState<SyncState>("syncing");
  const [lastError, setLastError] = useState("");
  const [ready, setReady] = useState(() => Object.keys(store.current.items).length > 0 || store.current.cursor > 0);
  const running = useRef<Promise<void> | null>(null);
  const again = useRef(false);
  const timer = useRef<number | undefined>(undefined);

  const persist = useCallback(() => {
    try {
      localStorage.setItem(storageKey(userId), JSON.stringify(store.current));
    } catch {
      setLastError("No hay más espacio en el navegador para guardar sin conexión");
    }
    setVersion((v) => v + 1);
  }, [userId]);

  const runSync = useCallback(async () => {
    const s = store.current;
    setState("syncing");
    try {
      for (let round = 0; round < 50; round++) {
        const sent = Object.values(s.pending).slice(0, 500);
        const res = await api.post<SyncResponse>("/api/sync", {
          since: s.cursor,
          changes: sent.map(({ kind, id, updated_at, deleted, data }) => ({ kind, id, updated_at, deleted, data })),
        });
        // Lo enviado deja de estar pendiente, salvo que se haya vuelto a editar mientras tanto.
        for (const it of sent) {
          const k = key(it.kind, it.id);
          if (s.pending[k]?.updated_at === it.updated_at) delete s.pending[k];
        }
        for (const r of res.rejected) {
          delete s.pending[key(r.kind, r.id)];
          onRejected(`No se pudo guardar un registro: ${r.error}`);
        }
        for (const ch of res.changes) {
          const k = key(ch.kind, ch.id);
          const local = s.pending[k];
          if (local && local.updated_at > ch.updated_at) continue; // hay una edición local más nueva
          if (ch.deleted) delete s.items[k];
          else s.items[k] = ch;
        }
        s.cursor = res.cursor;
        persist();
        if (!res.more && Object.keys(s.pending).length === 0) break;
      }
      setState("ok");
      setLastError("");
      setReady(true);
    } catch (e) {
      const offline = e instanceof ApiError && e.status === 0;
      setState(offline ? "offline" : "error");
      if (!offline) setLastError(e instanceof Error ? e.message : String(e));
      setReady(true); // se puede usar con lo guardado en el navegador
    }
  }, [onRejected, persist]);

  // Una sola sincronización a la vez; si piden otra mientras corre, se hace al terminar.
  const syncNow = useCallback(async () => {
    if (running.current) {
      again.current = true;
      return running.current;
    }
    running.current = (async () => {
      do {
        again.current = false;
        await runSync();
      } while (again.current);
    })();
    try {
      await running.current;
    } finally {
      running.current = null;
    }
  }, [runSync]);

  const schedule = useCallback(() => {
    clearTimeout(timer.current);
    timer.current = window.setTimeout(() => void syncNow(), 1200);
  }, [syncNow]);

  useEffect(() => {
    void syncNow();
    api.get<CatalogExercise[]>("/api/catalog").then((c) => {
      setCatalog(c);
      localStorage.setItem(CATALOG_KEY, JSON.stringify(c));
    }).catch(() => {});
    const online = () => void syncNow();
    const visible = () => document.visibilityState === "visible" && void syncNow();
    addEventListener("online", online);
    document.addEventListener("visibilitychange", visible);
    const t = setInterval(() => {
      if (Object.keys(store.current.pending).length > 0) void syncNow();
    }, 30000);
    return () => {
      removeEventListener("online", online);
      document.removeEventListener("visibilitychange", visible);
      clearInterval(t);
    };
  }, [syncNow]);

  const put = useCallback((it: Item) => {
    const k = key(it.kind, it.id);
    if (it.deleted) delete store.current.items[k];
    else store.current.items[k] = it;
    store.current.pending[k] = it;
    persist();
    schedule();
  }, [persist, schedule]);

  // Date.now() puede repetirse en dos ediciones seguidas: updated_at siempre crece.
  const stamp = (k: string) => Math.max(Date.now(), (store.current.items[k]?.updated_at ?? 0) + 1, (store.current.pending[k]?.updated_at ?? 0) + 1);

  const save = useCallback(<T,>(kind: Kind, id: string, data: T) => {
    put({ kind, id, updated_at: stamp(key(kind, id)), deleted: false, data });
  }, [put]);

  const remove = useCallback((kind: Kind, id: string) => {
    put({ kind, id, updated_at: stamp(key(kind, id)), deleted: true });
  }, [put]);

  const resetAndResync = useCallback(async () => {
    store.current = { cursor: 0, items: {}, pending: store.current.pending };
    persist();
    await syncNow();
  }, [persist, syncNow]);

  const value = useMemo<DataCtx>(() => {
    const all = Object.values(store.current.items);
    const of = <T,>(k: Kind) => all.filter((i) => i.kind === k && !i.deleted && i.data) as Item<T>[];
    const custom = of<ExerciseData>("exercise").map<Exercise>((i) => ({ id: i.id, ...i.data!, custom: true }));
    const exercises = [...catalog.map<Exercise>((c) => ({ ...c, custom: false })), ...custom]
      .sort((a, b) => a.name.localeCompare(b.name, "es"));
    const byId = new Map(exercises.map((e) => [e.id, e]));
    const wk = of<WorkoutData>("workout");
    const byDate = (a: Item<WorkoutData>, b: Item<WorkoutData>) =>
      b.data!.date.localeCompare(a.data!.date) || b.data!.started_at - a.data!.started_at;
    const active = wk.filter((w) => !w.data!.ended_at).sort((a, b) => b.data!.started_at - a.data!.started_at)[0] ?? null;
    return {
      ready, state, lastError,
      pendingCount: Object.keys(store.current.pending).length,
      exercises,
      exerciseById: (id: string) => byId.get(id) ?? { id, name: "Ejercicio borrado", muscle: "otro", equipment: "otro", custom: true },
      routines: of<RoutineData>("routine").sort((a, b) => a.data!.name.localeCompare(b.data!.name, "es")),
      workouts: wk.filter((w) => w.data!.ended_at).sort(byDate),
      active,
      measurements: of<MeasurementData>("measurement").sort((a, b) => b.data!.date.localeCompare(a.data!.date)),
      save, remove, syncNow, resetAndResync,
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [version, catalog, ready, state, lastError, save, remove, syncNow, resetAndResync]);

  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}

/** Borra los datos guardados en este navegador (al salir). */
export function clearLocalData(userId: string) {
  localStorage.removeItem(storageKey(userId));
}
