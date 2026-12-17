import { fmtDay, fmtDuration, fmtNum, today } from "../api";
import { useApp } from "../App";
import { useData } from "../data";
import { streakWeeks, weekly, workoutSetCount, workoutVolume } from "../stats";
import { Chart } from "../components/Chart";
import { useStartWorkout } from "./Workout";

export function Home() {
  const { user, go } = useApp();
  const { workouts, routines, active, measurements } = useData();
  const start = useStartWorkout();
  const weeks = weekly(workouts, 12);
  const thisWeek = weeks[weeks.length - 1];
  const last = workouts[0];
  const weight = measurements.find((m) => m.data!.values.peso);
  const activeRoutines = routines.filter((r) => !r.data!.archived);

  // Próximo día sugerido: el que sigue al último que se hizo de esa rutina.
  const suggestions = activeRoutines.flatMap((r) => {
    const days = r.data!.days;
    if (!days.length) return [];
    const lastOfRoutine = workouts.find((w) => w.data!.routine_id === r.id);
    const idx = lastOfRoutine ? days.findIndex((d) => d.name === lastOfRoutine.data!.day_name) : -1;
    const next = (idx + 1) % days.length;
    return [{ routine: r, dayIndex: next }];
  });

  return (
    <div className="stack">
      <div>
        <h1>Hola, {user.display_name.split(" ")[0]}</h1>
        <p className="muted" style={{ margin: "4px 0 0" }}>
          {thisWeek.count === 0 ? "Esta semana todavía no entrenaste." : `Esta semana: ${thisWeek.count} ${thisWeek.count === 1 ? "entrenamiento" : "entrenamientos"}.`}
        </p>
      </div>

      {active ? (
        <div className="card active-card">
          <div className="spread">
            <div>
              <h2 style={{ marginBottom: 4 }}>Entrenamiento en curso</h2>
              <div className="muted small">{active.data!.name || active.data!.day_name || "Libre"} · empezó hace {fmtDuration(Date.now() - active.data!.started_at)}</div>
            </div>
            <button className="primary" onClick={() => go("/entrenar")}>Continuar</button>
          </div>
        </div>
      ) : (
        <div className="card stack">
          <h2 style={{ margin: 0 }}>Empezar a entrenar</h2>
          {suggestions.length > 0 ? (
            <div className="start-grid">
              {suggestions.map(({ routine, dayIndex }) => (
                <button key={routine.id} className="start-btn" onClick={() => start(routine, dayIndex)}>
                  <span className="small muted">{routine.data!.name}</span>
                  <b>{routine.data!.days[dayIndex].name}</b>
                  <span className="small muted">{routine.data!.days[dayIndex].exercises.length} ejercicios</span>
                </button>
              ))}
              <button className="start-btn" onClick={() => start(null, 0)}><b>Entrenamiento libre</b><span className="small muted">sin rutina</span></button>
            </div>
          ) : (
            <div className="row">
              <button className="primary" onClick={() => start(null, 0)}>Entrenamiento libre</button>
              <a className="btn" href="#/rutinas/nueva">Crear una rutina</a>
            </div>
          )}
        </div>
      )}

      <div className="tiles">
        <div className="tile"><div className="k">Racha</div><div className="v">{streakWeeks(workouts)}</div><div className="d">semanas seguidas entrenando</div></div>
        <div className="tile"><div className="k">Este mes</div><div className="v">{workouts.filter((w) => w.data!.date.slice(0, 7) === today().slice(0, 7)).length}</div><div className="d">entrenamientos</div></div>
        <div className="tile"><div className="k">Volumen esta semana</div><div className="v">{fmtNum(thisWeek.volume / 1000, 1)} t</div><div className="d">peso × repeticiones</div></div>
        <div className="tile"><div className="k">Peso corporal</div><div className="v">{weight ? `${fmtNum(weight.data!.values.peso, 1)} kg` : "—"}</div><div className="d">{weight ? fmtDay(weight.data!.date) : <a href="#/medidas">cargar medida</a>}</div></div>
      </div>

      <div className="grid2">
        <div className="card">
          <h2>Entrenamientos por semana</h2>
          <Chart kind="bar" unit="entrenamientos" ariaLabel="Entrenamientos por semana, últimas 12 semanas"
            series={[{ key: "n", label: "Entrenamientos", color: "var(--series-1)", points: weeks.map((w) => ({ date: w.week, value: w.count })) }]} />
        </div>
        <div className="card">
          <h2>Último entrenamiento</h2>
          {last ? (
            <a href={`#/historial/${last.id}`} className="plain">
              <div className="spread"><b>{last.data!.name || last.data!.day_name || "Libre"}</b><span className="muted small">{fmtDay(last.data!.date)}</span></div>
              <div className="muted small">{fmtDuration(last.data!.ended_at - last.data!.started_at)} · {workoutSetCount(last.data!)} series · {fmtNum(workoutVolume(last.data!))} kg</div>
              <ExerciseList w={last.data!.exercises.map((e) => e.exercise_id)} />
            </a>
          ) : <p className="muted">Todavía no registraste entrenamientos.</p>}
        </div>
      </div>
    </div>
  );
}

function ExerciseList({ w }: { w: string[] }) {
  const { exerciseById } = useData();
  return <ul className="compact">{w.map((id, i) => <li key={i}>{exerciseById(id).name}</li>)}</ul>;
}
