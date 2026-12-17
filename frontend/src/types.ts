export interface User {
  id: string;
  username: string;
  display_name: string;
  role: "admin" | "member";
  disabled: boolean;
  must_change_password: boolean;
  created_at: string;
  last_login?: string;
  last_sync?: string;
}

export interface MeasureType { key: string; label: string; unit: string }

export interface Meta {
  version: string;
  min_password: number;
  muscles: string[];
  equipment: string[];
  measure_types: MeasureType[];
}

export interface CatalogExercise { id: string; name: string; muscle: string; equipment: string }

export type Kind = "exercise" | "routine" | "workout" | "measurement";

/** Unidad de sincronización: igual que en el backend y en la app Android. */
export interface Item<T = unknown> {
  kind: Kind;
  id: string;
  updated_at: number;
  deleted: boolean;
  data?: T;
  seq?: number;
}

export interface ExerciseData { name: string; muscle: string; equipment: string; notes: string }

export interface RoutineExercise { exercise_id: string; sets: number; reps: string; weight: number; rest_sec: number; notes: string }
export interface RoutineDay { name: string; exercises: RoutineExercise[] }
export interface RoutineData { name: string; notes: string; archived: boolean; days: RoutineDay[] }

export interface WorkoutSet { reps: number; weight: number; done: boolean; warmup: boolean }
export interface WorkoutExercise { exercise_id: string; notes: string; rest_sec: number; sets: WorkoutSet[] }
export interface WorkoutData {
  date: string;
  started_at: number;
  ended_at: number;
  routine_id: string;
  day_name: string;
  name: string;
  notes: string;
  exercises: WorkoutExercise[];
}

export interface MeasurementData { date: string; values: Record<string, number>; notes: string }

/** Ejercicio para mostrar: del catálogo o propio. */
export interface Exercise { id: string; name: string; muscle: string; equipment: string; custom: boolean; notes?: string }

export interface AuditEntry { id: string; time: string; username: string; action: string; target: string; ip: string }

export interface AdminOverview {
  version: string;
  users: number;
  active_users_30d: number;
  max_items: number;
  user_stats: { id: string; username: string; items: number; last_sync?: string }[];
  audit: AuditEntry[];
  app: {
    uptime: string;
    requests: number;
    errors: number;
    p50_ms: number;
    p95_ms: number;
    p99_ms: number;
    routes: { route: string; count: number; errors: number; client_errors: number; avg_ms: number }[];
    events: Record<string, number>;
  };
}
