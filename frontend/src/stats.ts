// Cálculos de progreso. La app Android tiene los mismos (Stats.kt): si se cambia uno, cambiar el otro.
import { isoLocal } from "./api";
import type { Item, WorkoutData, WorkoutSet } from "./types";

/** Series que cuentan: hechas y que no son de aproximación. */
export const workingSets = (sets: WorkoutSet[]) => sets.filter((s) => s.done && !s.warmup && s.reps > 0);

/** 1RM estimado (Epley). Con 1 repetición es el peso levantado. */
export const e1rm = (weight: number, reps: number) => (reps <= 1 ? weight : weight * (1 + reps / 30));

/** Volumen = Σ peso × repeticiones de las series que cuentan. */
export const setsVolume = (sets: WorkoutSet[]) => workingSets(sets).reduce((a, s) => a + Math.max(0, s.weight) * s.reps, 0);

export const workoutVolume = (w: WorkoutData) => w.exercises.reduce((a, e) => a + setsVolume(e.sets), 0);
export const workoutSetCount = (w: WorkoutData) => w.exercises.reduce((a, e) => a + workingSets(e.sets).length, 0);

export interface ExercisePoint {
  date: string;
  maxWeight: number;
  bestE1rm: number;
  volume: number;
  bestSet: WorkoutSet;
}

/** Una entrada por entrenamiento en el que se hizo el ejercicio, de la más vieja a la más nueva. */
export function exerciseHistory(workouts: Item<WorkoutData>[], exerciseId: string): ExercisePoint[] {
  const out: ExercisePoint[] = [];
  for (const w of [...workouts].reverse()) {
    const sets = w.data!.exercises.filter((e) => e.exercise_id === exerciseId).flatMap((e) => workingSets(e.sets));
    if (!sets.length) continue;
    let best = sets[0];
    for (const s of sets) if (e1rm(s.weight, s.reps) > e1rm(best.weight, best.reps)) best = s;
    out.push({
      date: w.data!.date,
      maxWeight: Math.max(...sets.map((s) => s.weight)),
      bestE1rm: Math.round(e1rm(best.weight, best.reps) * 10) / 10,
      volume: sets.reduce((a, s) => a + Math.max(0, s.weight) * s.reps, 0),
      bestSet: best,
    });
  }
  return out;
}

/** Últimas series hechas de un ejercicio (para sugerir pesos al empezar). */
export function lastSets(workouts: Item<WorkoutData>[], exerciseId: string): WorkoutSet[] | null {
  for (const w of workouts) {
    const ex = w.data!.exercises.find((e) => e.exercise_id === exerciseId && e.sets.some((s) => s.done));
    if (ex) return ex.sets.filter((s) => s.done);
  }
  return null;
}

/** Lunes de la semana de una fecha AAAA-MM-DD. */
export function weekStart(iso: string) {
  const d = new Date(iso + "T12:00:00");
  d.setDate(d.getDate() - ((d.getDay() + 6) % 7));
  return isoLocal(d);
}

/** Entrenamientos y volumen por semana, las últimas n semanas (incluye semanas vacías). */
export function weekly(workouts: Item<WorkoutData>[], n = 12) {
  const start = new Date(weekStart(isoLocal(new Date())) + "T12:00:00");
  const weeks: { week: string; count: number; volume: number }[] = [];
  for (let i = n - 1; i >= 0; i--) {
    const d = new Date(start);
    d.setDate(d.getDate() - i * 7);
    weeks.push({ week: isoLocal(d), count: 0, volume: 0 });
  }
  const idx = new Map(weeks.map((w, i) => [w.week, i]));
  for (const w of workouts) {
    const i = idx.get(weekStart(w.data!.date));
    if (i === undefined) continue;
    weeks[i].count++;
    weeks[i].volume += workoutVolume(w.data!);
  }
  return weeks;
}

/** Semanas seguidas (hasta la actual) con al menos un entrenamiento. */
export function streakWeeks(workouts: Item<WorkoutData>[]) {
  const set = new Set(workouts.map((w) => weekStart(w.data!.date)));
  const d = new Date(weekStart(isoLocal(new Date())) + "T12:00:00");
  let n = 0;
  if (!set.has(isoLocal(d))) d.setDate(d.getDate() - 7); // la semana actual todavía puede sumarse
  while (set.has(isoLocal(d))) {
    n++;
    d.setDate(d.getDate() - 7);
  }
  return n;
}

/** Récord personal: el mejor 1RM estimado de cada ejercicio. */
export function personalRecords(workouts: Item<WorkoutData>[]) {
  const best = new Map<string, { date: string; set: WorkoutSet; e1rm: number; maxWeight: number }>();
  for (const w of workouts) {
    for (const e of w.data!.exercises) {
      for (const s of workingSets(e.sets)) {
        const v = e1rm(s.weight, s.reps);
        const cur = best.get(e.exercise_id);
        if (!cur) best.set(e.exercise_id, { date: w.data!.date, set: s, e1rm: v, maxWeight: s.weight });
        else {
          cur.maxWeight = Math.max(cur.maxWeight, s.weight);
          if (v > cur.e1rm) Object.assign(cur, { date: w.data!.date, set: s, e1rm: v });
        }
      }
    }
  }
  return best;
}

/** Primer número de un texto de repeticiones: "8-12" → 8, "al fallo" → 0. */
export const repsTarget = (reps: string) => {
  const m = /\d+/.exec(reps);
  return m ? Number(m[0]) : 0;
};
