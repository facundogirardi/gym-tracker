import { useEffect, useRef, useState } from "react";
import { fmtClock, fmtDuration, fmtNum, newId, today } from "../api";
import { useApp } from "../App";
import { useData } from "../data";
import { lastSets, repsTarget } from "../stats";
import type { Item, RoutineData, WorkoutData, WorkoutExercise, WorkoutSet } from "../types";
import { ExercisePicker } from "../components/ExercisePicker";
import { NumInput } from "../components/NumInput";

/** Crea un entrenamiento (de un día de rutina o libre) y abre la pantalla de entrenar. */
export function useStartWorkout() {
  const { save, active, workouts } = useData();
  const { go } = useApp();
  return (routine: Item<RoutineData> | null, dayIndex: number) => {
    if (active && !confirm("Ya hay un entrenamiento en curso. ¿Empezar otro? (el actual queda en curso)")) {
      go("/entrenar");
      return;
    }
    const day = routine?.data!.days[dayIndex];
    const exercises: WorkoutExercise[] = (day?.exercises ?? []).map((re) => {
      // Sugerencia: lo que se hizo la última vez; si no hay, lo que dice la rutina.
      const prev = lastSets(workouts, re.exercise_id)?.filter((s) => !s.warmup) ?? [];
      const n = Math.max(1, re.sets || prev.length || 3);
      const sets: WorkoutSet[] = Array.from({ length: n }, (_, i) => {
        const p = prev[Math.min(i, prev.length - 1)];
        return { reps: repsTarget(re.reps) || p?.reps || 0, weight: re.weight || p?.weight || 0, done: false, warmup: false };
      });
      return { exercise_id: re.exercise_id, notes: re.notes, rest_sec: re.rest_sec || 90, sets };
    });
    const now = Date.now();
    save<WorkoutData>("workout", newId(), {
      date: today(), started_at: now, ended_at: 0, routine_id: routine?.id ?? "", day_name: day?.name ?? "",
      name: routine ? `${routine.data!.name} · ${day!.name}` : "", notes: "", exercises,
    });
    go("/entrenar");
  };
}

export function WorkoutPage() {
  const { active, routines } = useData();
  const start = useStartWorkout();
  if (active) return <WorkoutEditor item={active} mode="active" />;
  const list = routines.filter((r) => !r.data!.archived && r.data!.days.length);
  return (
    <div className="stack">
      <h1>Entrenar</h1>
      <div className="card stack">
        <button className="primary" style={{ alignSelf: "flex-start" }} onClick={() => start(null, 0)}>Empezar entrenamiento libre</button>
        <p className="muted small" style={{ margin: 0 }}>O elegí un día de una rutina: se cargan los ejercicios con los pesos de la última vez.</p>
      </div>
      {list.map((r) => (
        <div key={r.id} className="card">
          <h2>{r.data!.name}</h2>
          <div className="start-grid">
            {r.data!.days.map((d, i) => (
              <button key={i} className="start-btn" onClick={() => start(r, i)}>
                <b>{d.name}</b>
                <span className="small muted">{d.exercises.length} ejercicios</span>
              </button>
            ))}
          </div>
        </div>
      ))}
      {list.length === 0 && <p className="muted">No tenés rutinas todavía. <a href="#/rutinas/nueva">Crear una rutina</a></p>}
    </div>
  );
}

/** Editor de un entrenamiento: en curso (con temporizador de descanso) o ya terminado. */
export function WorkoutEditor({ item, mode }: { item: Item<WorkoutData>; mode: "active" | "edit" }) {
  const { save, remove, exerciseById, workouts } = useData();
  const { go, toast } = useApp();
  const w = item.data!;
  const [picker, setPicker] = useState(false);
  const [rest, setRest] = useState<{ until: number; total: number } | null>(null);
  const now = useNow(mode === "active" ? 1000 : 0);

  const update = (f: (d: WorkoutData) => WorkoutData) => save<WorkoutData>("workout", item.id, f(structuredClone(w)));
  const setEx = (i: number, f: (e: WorkoutExercise) => void) => update((d) => { f(d.exercises[i]); return d; });

  const toggleDone = (ei: number, si: number) => {
    const ex = w.exercises[ei];
    const done = !ex.sets[si].done;
    setEx(ei, (e) => { e.sets[si].done = done; });
    if (done && mode === "active" && ex.rest_sec > 0) setRest({ until: Date.now() + ex.rest_sec * 1000, total: ex.rest_sec });
  };

  const finish = () => {
    const pending = w.exercises.reduce((a, e) => a + e.sets.filter((s) => !s.done).length, 0);
    if (pending && !confirm(`Quedan ${pending} series sin marcar como hechas: no se guardan. ¿Terminar?`)) return;
    save<WorkoutData>("workout", item.id, {
      ...w,
      ended_at: Date.now(),
      exercises: w.exercises.map((e) => ({ ...e, sets: e.sets.filter((s) => s.done) })).filter((e) => e.sets.length),
    });
    toast("¡Entrenamiento guardado!");
    go(`/historial/${item.id}`);
  };

  const discard = () => {
    if (!confirm(mode === "active" ? "¿Descartar este entrenamiento? No se guarda nada." : "¿Borrar este entrenamiento del historial?")) return;
    remove("workout", item.id);
    go(mode === "active" ? "/" : "/historial");
  };

  const done = w.exercises.reduce((a, e) => a + e.sets.filter((s) => s.done).length, 0);
  const total = w.exercises.reduce((a, e) => a + e.sets.length, 0);

  return (
    <div className="stack workout">
      <div className="spread">
        <div style={{ flex: 1, minWidth: 220 }}>
          <input className="title-input" value={w.name} placeholder={w.day_name || "Entrenamiento libre"} aria-label="Nombre del entrenamiento"
            onChange={(e) => update((d) => ({ ...d, name: e.target.value }))} />
          <div className="muted small">
            {mode === "active"
              ? <>⏱ {fmtDuration(now - w.started_at)} · {done}/{total} series</>
              : <label className="row" style={{ flexDirection: "row", gap: 8 }}>Fecha
                  <input type="date" value={w.date} style={{ width: "auto" }} onChange={(e) => e.target.value && update((d) => ({ ...d, date: e.target.value }))} />
                  · duración {fmtDuration(w.ended_at - w.started_at)}
                </label>}
          </div>
        </div>
        <div className="row">
          <button className="danger" onClick={discard}>{mode === "active" ? "Descartar" : "Borrar"}</button>
          {mode === "active" ? <button className="primary" onClick={finish}>Terminar</button> : <button onClick={() => go("/historial")}>Listo</button>}
        </div>
      </div>

      {w.exercises.map((ex, ei) => {
        const prev = lastSets(workouts.filter((x) => x.id !== item.id), ex.exercise_id);
        return (
          <div key={ei} className="card ex-card">
            <div className="spread">
              <h2 style={{ margin: 0 }}><a href={`#/progreso/${ex.exercise_id}`} className="plain">{exerciseById(ex.exercise_id).name}</a></h2>
              <div className="row" style={{ gap: 2 }}>
                <button className="ghost" aria-label="Subir" disabled={ei === 0} onClick={() => update((d) => { [d.exercises[ei - 1], d.exercises[ei]] = [d.exercises[ei], d.exercises[ei - 1]]; return d; })}>↑</button>
                <button className="ghost" aria-label="Bajar" disabled={ei === w.exercises.length - 1} onClick={() => update((d) => { [d.exercises[ei + 1], d.exercises[ei]] = [d.exercises[ei], d.exercises[ei + 1]]; return d; })}>↓</button>
                <button className="ghost danger" aria-label="Quitar ejercicio" onClick={() => confirm("¿Quitar este ejercicio?") && update((d) => { d.exercises.splice(ei, 1); return d; })}>✕</button>
              </div>
            </div>
            {prev && <div className="muted small">Última vez: {prev.map((s) => `${fmtNum(s.weight, 2)}×${s.reps}`).join(" · ")}</div>}
            <table className="sets">
              <thead><tr><th>Serie</th><th>kg</th><th>Reps</th><th aria-label="Hecha">✓</th><th /></tr></thead>
              <tbody>
                {ex.sets.map((s, si) => (
                  <tr key={si} className={s.done ? "done" : ""}>
                    <td>
                      <button className={"set-n" + (s.warmup ? " warm" : "")} title="Tocá para marcarla como serie de aproximación"
                        onClick={() => setEx(ei, (e) => { e.sets[si].warmup = !e.sets[si].warmup; })}>
                        {s.warmup ? "A" : ex.sets.slice(0, si + 1).filter((x) => !x.warmup).length}
                      </button>
                    </td>
                    <td><NumInput label={`Peso serie ${si + 1}`} value={s.weight} onChange={(v) => setEx(ei, (e) => { e.sets[si].weight = v; })} /></td>
                    <td><NumInput label={`Repeticiones serie ${si + 1}`} decimals={0} value={s.reps} onChange={(v) => setEx(ei, (e) => { e.sets[si].reps = v; })} /></td>
                    <td><button className={"check" + (s.done ? " on" : "")} aria-pressed={s.done} aria-label="Serie hecha" onClick={() => toggleDone(ei, si)}>✓</button></td>
                    <td><button className="ghost" aria-label="Borrar serie" onClick={() => setEx(ei, (e) => { e.sets.splice(si, 1); })}>−</button></td>
                  </tr>
                ))}
              </tbody>
            </table>
            <div className="row">
              <button onClick={() => setEx(ei, (e) => { const l = e.sets[e.sets.length - 1]; e.sets.push({ reps: l?.reps ?? 0, weight: l?.weight ?? 0, done: false, warmup: false }); })}>＋ Serie</button>
              <label className="row small" style={{ flexDirection: "row", gap: 6, marginLeft: "auto" }}>Descanso
                <select value={ex.rest_sec} style={{ width: "auto" }} onChange={(e) => setEx(ei, (x) => { x.rest_sec = Number(e.target.value); })}>
                  {[0, 30, 45, 60, 90, 120, 150, 180, 240, 300].map((v) => <option key={v} value={v}>{v ? fmtClock(v) : "sin"}</option>)}
                </select>
              </label>
            </div>
            <input placeholder="Notas del ejercicio" value={ex.notes} aria-label="Notas del ejercicio" onChange={(e) => setEx(ei, (x) => { x.notes = e.target.value; })} />
          </div>
        );
      })}

      <button onClick={() => setPicker(true)} style={{ alignSelf: "flex-start" }}>＋ Agregar ejercicio</button>
      <label>Notas del entrenamiento
        <textarea rows={2} value={w.notes} onChange={(e) => update((d) => ({ ...d, notes: e.target.value }))} />
      </label>

      {picker && (
        <ExercisePicker onClose={() => setPicker(false)} onPick={(id) => {
          setPicker(false);
          const prev = lastSets(workouts, id)?.filter((s) => !s.warmup) ?? [];
          const sets = (prev.length ? prev : [{ reps: 10, weight: 0 }, { reps: 10, weight: 0 }, { reps: 10, weight: 0 }])
            .map((p) => ({ reps: p.reps, weight: p.weight, done: false, warmup: false }));
          update((d) => { d.exercises.push({ exercise_id: id, notes: "", rest_sec: 90, sets }); return d; });
        }} />
      )}
      {rest && <RestTimer rest={rest} onChange={setRest} />}
    </div>
  );
}

function useNow(every: number) {
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    if (!every) return;
    const t = setInterval(() => setNow(Date.now()), every);
    return () => clearInterval(t);
  }, [every]);
  return now;
}

/** Cuenta regresiva del descanso. Al terminar suena un pitido y vibra (si el dispositivo puede). */
function RestTimer({ rest, onChange }: { rest: { until: number; total: number }; onChange: (r: { until: number; total: number } | null) => void }) {
  const now = useNow(250);
  const left = Math.ceil((rest.until - now) / 1000);
  const fired = useRef(false);
  useEffect(() => {
    fired.current = false;
  }, [rest.until]);
  useEffect(() => {
    if (left > 0 || fired.current) return;
    fired.current = true;
    beep();
    navigator.vibrate?.([300, 150, 300]);
    const t = setTimeout(() => onChange(null), 4000);
    return () => clearTimeout(t);
  }, [left, onChange]);
  const pct = Math.max(0, Math.min(100, (left / rest.total) * 100));
  return (
    <div className={"rest-bar" + (left <= 0 ? " over" : "")} role="timer" aria-live="polite">
      <div className="rest-fill" style={{ width: `${pct}%` }} />
      <span className="rest-time">{left > 0 ? `Descanso ${fmtClock(left)}` : "¡A la próxima serie!"}</span>
      <div className="row" style={{ gap: 4 }}>
        <button onClick={() => onChange({ ...rest, until: rest.until - 15000 })}>−15 s</button>
        <button onClick={() => onChange({ until: rest.until + 15000, total: rest.total + 15 })}>+15 s</button>
        <button onClick={() => onChange(null)}>Saltar</button>
      </div>
    </div>
  );
}

function beep() {
  try {
    const ctx = new AudioContext();
    [0, 0.25, 0.5].forEach((t) => {
      const o = ctx.createOscillator();
      const g = ctx.createGain();
      o.frequency.value = 880;
      g.gain.setValueAtTime(0.2, ctx.currentTime + t);
      g.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + t + 0.2);
      o.connect(g).connect(ctx.destination);
      o.start(ctx.currentTime + t);
      o.stop(ctx.currentTime + t + 0.2);
    });
  } catch {
    /* sin audio */
  }
}
