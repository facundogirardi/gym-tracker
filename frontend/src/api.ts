// Cliente de la API. Todas las escrituras llevan X-Requested-With (protección CSRF).

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

let onUnauthorized: () => void = () => {};
export function setUnauthorizedHandler(fn: () => void) {
  onUnauthorized = fn;
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { "X-Requested-With": "gym-tracker" };
  let payload: BodyInit | undefined;
  if (body !== undefined) {
    headers["Content-Type"] = "application/json";
    payload = JSON.stringify(body);
  }
  let res: Response;
  try {
    res = await fetch(path, { method, headers, body: payload, credentials: "same-origin" });
  } catch {
    throw new ApiError(0, "Sin conexión con el servidor");
  }
  if (res.status === 401 && !path.endsWith("/auth/login")) onUnauthorized();
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  let data: { error?: string } | undefined;
  try {
    data = text ? JSON.parse(text) : undefined;
  } catch {
    throw new ApiError(res.status, `Error ${res.status}`);
  }
  if (!res.ok) throw new ApiError(res.status, data?.error ?? `Error ${res.status}`);
  return data as T;
}

export const api = {
  get: <T>(path: string) => request<T>("GET", path),
  post: <T>(path: string, body?: unknown) => request<T>("POST", path, body ?? {}),
  patch: <T>(path: string, body: unknown) => request<T>("PATCH", path, body),
  del: (path: string) => request<void>("DELETE", path),
};

export const fmtDate = (iso: string) => {
  if (!iso) return "";
  const [y, m, d] = iso.slice(0, 10).split("-");
  return `${d}/${m}/${y}`;
};

const WEEKDAYS = ["dom", "lun", "mar", "mié", "jue", "vie", "sáb"];
export const fmtDay = (iso: string) => `${WEEKDAYS[new Date(iso + "T12:00:00").getDay()]} ${fmtDate(iso)}`;

/** Fecha y hora local como DD/MM/AAAA HH:MM. */
export const fmtDateTime = (iso: string | number) => {
  const d = new Date(iso);
  if (!iso || Number.isNaN(d.getTime()) || d.getFullYear() < 1971) return "";
  const p = (n: number) => String(n).padStart(2, "0");
  return `${p(d.getDate())}/${p(d.getMonth() + 1)}/${d.getFullYear()} ${p(d.getHours())}:${p(d.getMinutes())}`;
};

export const fmtNum = (v: number, dec = 0) =>
  v.toLocaleString("es-AR", { maximumFractionDigits: dec, minimumFractionDigits: 0 });

/** Duración en minutos como "1 h 05 min" o "45 min". */
export const fmtDuration = (ms: number) => {
  const min = Math.max(0, Math.round(ms / 60000));
  return min >= 60 ? `${Math.floor(min / 60)} h ${String(min % 60).padStart(2, "0")} min` : `${min} min`;
};

/** Segundos como M:SS. */
export const fmtClock = (s: number) => `${Math.floor(s / 60)}:${String(Math.max(0, s) % 60).padStart(2, "0")}`;

export const isoLocal = (d: Date) => new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
export const today = () => isoLocal(new Date());
export const daysAgo = (n: number) => {
  const d = new Date();
  d.setDate(d.getDate() - n);
  return isoLocal(d);
};

export const MUSCLE_LABELS: Record<string, string> = {
  pecho: "Pecho", espalda: "Espalda", hombros: "Hombros", biceps: "Bíceps", triceps: "Tríceps",
  antebrazos: "Antebrazos", cuadriceps: "Cuádriceps", isquios: "Isquiotibiales", gluteos: "Glúteos",
  gemelos: "Gemelos", abdomen: "Abdomen", cardio: "Cardio", cuerpo_completo: "Cuerpo completo", otro: "Otro",
};

export const EQUIPMENT_LABELS: Record<string, string> = {
  barra: "Barra", mancuernas: "Mancuernas", maquina: "Máquina", polea: "Polea", peso_corporal: "Peso corporal",
  kettlebell: "Kettlebell", banda: "Banda", smith: "Smith", otro: "Otro",
};

export const newId = () => crypto.randomUUID();
