import { fmtDay, fmtDuration, fmtNum } from "../api";
import { useData } from "../data";
import { personalRecords, workoutSetCount, workoutVolume } from "../stats";
import { WorkoutEditor } from "./Workout";

export function History({ id }: { id?: string }) {
  const { workouts, exerciseById } = useData();
  if (id) {
    const w = workouts.find((x) => x.id === id);
    if (!w) return <p className="muted">Ese entrenamiento no existe (¿se borró?). <a href="#/historial">Volver</a></p>;
    return <WorkoutEditor key={w.id} item={w} mode="edit" />;
  }

  // Récords: se marca el entrenamiento en el que se logró el mejor 1RM estimado de cada ejercicio.
  const prs = personalRecords(workouts);
  const prByWorkout = new Map<string, number>();
  for (const w of workouts) {
    let n = 0;
    for (const [exId, pr] of prs) if (pr.date === w.data!.date && w.data!.exercises.some((e) => e.exercise_id === exId)) n++;
    if (n) prByWorkout.set(w.id, n);
  }

  let month = "";
  return (
    <div className="stack">
      <h1>Historial</h1>
      {workouts.length === 0 && <p className="muted">Cuando termines un entrenamiento va a aparecer acá.</p>}
      <ul className="history">
        {workouts.map((w) => {
          const d = w.data!;
          const m = new Date(d.date + "T12:00:00").toLocaleDateString("es-AR", { month: "long", year: "numeric" });
          const header = m !== month ? (month = m) : null;
          return (
            <li key={w.id}>
              {header && <h3 className="month">{header}</h3>}
              <a href={`#/historial/${w.id}`} className="card plain history-item">
                <div className="spread">
                  <b>{d.name || d.day_name || "Entrenamiento libre"}</b>
                  <span className="muted small">{fmtDay(d.date)}</span>
                </div>
                <div className="muted small">
                  {fmtDuration(d.ended_at - d.started_at)} · {workoutSetCount(d)} series · {fmtNum(workoutVolume(d))} kg
                  {prByWorkout.get(w.id) ? <span className="chip pr">🏆 {prByWorkout.get(w.id)} récord{prByWorkout.get(w.id)! > 1 ? "s" : ""}</span> : null}
                </div>
                <div className="small">{d.exercises.map((e) => `${exerciseById(e.exercise_id).name} (${e.sets.length})`).join(" · ")}</div>
              </a>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
