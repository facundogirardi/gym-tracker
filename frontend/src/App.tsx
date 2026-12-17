import { createContext, useCallback, useContext, useEffect, useState } from "react";
import { api, setUnauthorizedHandler } from "./api";
import type { Meta, User } from "./types";
import { clearLocalData, DataProvider, useData } from "./data";
import { Login } from "./pages/Login";
import { ChangePassword } from "./pages/ChangePassword";
import { Home } from "./pages/Home";
import { WorkoutPage } from "./pages/Workout";
import { History } from "./pages/History";
import { Routines } from "./pages/Routines";
import { Exercises } from "./pages/Exercises";
import { Progress } from "./pages/Progress";
import { Measurements } from "./pages/Measurements";
import { Admin } from "./pages/Admin";

interface Ctx {
  user: User;
  meta: Meta;
  toast: (msg: string) => void;
  go: (hash: string) => void;
}

const AppCtx = createContext<Ctx | null>(null);
export const useApp = () => useContext(AppCtx)!;

export function Logo() {
  return (
    <svg viewBox="0 0 32 32" aria-hidden="true">
      <rect width="32" height="32" rx="8" fill="var(--brand)" />
      <path d="M6 13h3v-3h3v12H9v-3H6zM26 13h-3v-3h-3v12h3v-3h3zM12 14.5h8v3h-8z" fill="var(--brand-ink)" />
    </svg>
  );
}

function useHash() {
  const [hash, setHash] = useState(location.hash.slice(1) || "/");
  useEffect(() => {
    const f = () => setHash(location.hash.slice(1) || "/");
    addEventListener("hashchange", f);
    return () => removeEventListener("hashchange", f);
  }, []);
  return hash;
}

export function App() {
  const [user, setUser] = useState<User | null | undefined>(undefined);
  const [meta, setMeta] = useState<Meta | null>(null);
  const [toastMsg, setToast] = useState("");

  const toast = useCallback((m: string) => {
    setToast(m);
    setTimeout(() => setToast(""), 3500);
  }, []);

  useEffect(() => {
    setUnauthorizedHandler(() => setUser(null));
    api.get<Meta>("/api/meta").then(setMeta).catch(() => setMeta(null));
    api.get<User>("/api/auth/me").then(setUser).catch(() => setUser(null));
  }, []);

  if (user === undefined || !meta) return <div className="center"><div className="spinner" /></div>;
  if (user === null) return <Login onLogin={setUser} />;
  if (user.must_change_password) return <div className="login-wrap"><div className="card login"><ChangePassword user={user} onDone={setUser} forced /></div></div>;

  return (
    <AppCtx.Provider value={{ user, meta, toast, go: (h) => { location.hash = h; } }}>
      <DataProvider key={user.id} userId={user.id} onRejected={toast}>
        <Shell setUser={setUser} />
      </DataProvider>
      {toastMsg && <div className="toast" role="status">{toastMsg}</div>}
    </AppCtx.Provider>
  );
}

const NAV = [
  { path: "", icon: "🏠", label: "Inicio" },
  { path: "entrenar", icon: "🏋️", label: "Entrenar" },
  { path: "historial", icon: "📅", label: "Historial" },
  { path: "rutinas", icon: "📋", label: "Rutinas" },
  { path: "ejercicios", icon: "💪", label: "Ejercicios" },
  { path: "progreso", icon: "📈", label: "Progreso" },
  { path: "medidas", icon: "📏", label: "Medidas" },
];

function Shell({ setUser }: { setUser: (u: User | null) => void }) {
  const { user } = useApp();
  const data = useData();
  const hash = useHash();
  const [menu, setMenu] = useState(false);
  useEffect(() => setMenu(false), [hash]);

  const logout = async () => {
    if (data.pendingCount > 0 && !confirm(`Hay ${data.pendingCount} cambios sin subir al servidor. Si salís ahora se pierden. ¿Salir igual?`)) return;
    await api.post("/api/auth/logout").catch(() => {});
    clearLocalData(user.id);
    setUser(null);
    location.hash = "/";
  };

  if (!data.ready) return <div className="center"><div className="spinner" /></div>;

  const parts = hash.split("/").filter(Boolean);
  let page: React.ReactNode;
  switch (parts[0]) {
    case "entrenar": page = <WorkoutPage />; break;
    case "historial": page = <History id={parts[1]} />; break;
    case "rutinas": page = <Routines id={parts[1]} />; break;
    case "ejercicios": page = <Exercises />; break;
    case "progreso": page = <Progress exerciseId={parts[1]} />; break;
    case "medidas": page = <Measurements />; break;
    case "admin": page = user.role === "admin" ? <Admin tab={parts[1] ?? "estado"} /> : <Home />; break;
    case "cuenta": page = <Account onUser={setUser} />; break;
    default: page = <Home />;
  }

  return (
    <div className="layout">
      <aside className={"sidebar" + (menu ? " open" : "")} aria-label="Navegación">
        <div className="brand"><Logo /> Gym Tracker</div>
        {NAV.map((n) => (
          <a key={n.path} href={`#/${n.path}`} className={"nav-item" + ((parts[0] ?? "") === n.path ? " active" : "")}>
            <span aria-hidden="true">{n.icon}</span> {n.label}
            {n.path === "entrenar" && data.active && <span className="dot" title="Entrenamiento en curso" />}
          </a>
        ))}
        <div className="bottom">
          <SyncBadge />
          {user.role === "admin" && <a className={"nav-item" + (parts[0] === "admin" ? " active" : "")} href="#/admin">⚙️ Administración</a>}
          <a className={"nav-item" + (parts[0] === "cuenta" ? " active" : "")} href="#/cuenta">🔑 Mi cuenta</a>
          <button className="nav-item" onClick={logout}>↩ Salir <span className="muted small">({user.username})</span></button>
        </div>
      </aside>
      <main className="content">
        <button className="menu-btn" onClick={() => setMenu(true)} aria-label="Abrir menú" style={{ marginBottom: 12 }}>☰ Menú</button>
        {page}
      </main>
    </div>
  );
}

function SyncBadge() {
  const { state, pendingCount, lastError, syncNow } = useData();
  const text =
    state === "syncing" ? "Sincronizando…" :
    state === "offline" ? `Sin conexión${pendingCount ? ` · ${pendingCount} por subir` : ""}` :
    state === "error" ? "Error al sincronizar" :
    pendingCount ? `${pendingCount} por subir` : "Todo guardado";
  return (
    <button className={"sync-badge " + state} onClick={() => void syncNow()} title={lastError || "Sincronizar ahora"}>
      <i aria-hidden="true" /> {text}
    </button>
  );
}

function Account({ onUser }: { onUser: (u: User) => void }) {
  const { user, toast } = useApp();
  const { resetAndResync } = useData();
  return (
    <div className="stack" style={{ maxWidth: 520 }}>
      <h1>Mi cuenta</h1>
      <div className="card">
        <ChangePassword user={user} onDone={(u) => { onUser(u); toast("Contraseña actualizada"); }} />
      </div>
      <div className="card stack">
        <h2>Datos en este navegador</h2>
        <p className="muted small" style={{ margin: 0 }}>
          Tus rutinas y entrenamientos se guardan también en este navegador para poder usarlos sin conexión.
          Si ves algo raro, volvé a bajar todo desde el servidor (lo que no se subió todavía se conserva).
        </p>
        <button onClick={async () => { await resetAndResync(); toast("Datos actualizados desde el servidor"); }}>Volver a bajar todo</button>
      </div>
    </div>
  );
}
