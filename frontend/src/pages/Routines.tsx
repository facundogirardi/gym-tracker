import { useState } from "react";
import { fmtClock, newId } from "../api";
import { useApp } from "../App";
import { useData } from "../data";
import type { Item, RoutineData } from "../types";
import { ExercisePicker } from "../components/ExercisePicker";
import { NumInput } from "../components/NumInput";
import { useStartWorkout } from "./Workout";

export function Routines({ id }: { id?: string }) {
  const { routines } = useData();
  const [showArchived, setShowArchived] = useState(false);
  if (id === "nueva") return <RoutineEditor key="nueva" />;
  if (id) {
    const r = routines.find((x) => x.id === id);
    if (!r) return <p className="muted">Esa rutina no existe. <a href="#/rutinas">Volver</a></p>;
    return <RoutineEditor key={r.id} item={r} />;
  }
  const list = routines.filter((r) => showArchived || !r.data!.archived);
  return (
    <div className="stack">
      <div className="spread">
        <h1>Rutinas</h1>
        <a className="btn primary" href="#/rutinas/nueva">＋ Nueva rutina</a>
      </div>
      {list.length === 0 && <p className="muted">Armá tu rutina con sus días (por ejemplo «Día A: pecho y tríceps») y los ejercicios de cada día.</p>}
      <div className="grid2">
        {list.map((r) => <RoutineCard key={r.id} r={r} />)}
      </div>
      {routines.some((r) => r.data!.archived) && (
        <label className="check small"><input type="checkbox" checked={showArchived} onChange={(e) => setShowArchived(e.target.checked)} /> Mostrar archivadas</label>
      )}
    </div>
  );
}

function RoutineCard({ r }: { r: Item<RoutineData> }) {
  const { exerciseById } = useData();
  const start = useStartWorkout();
  return (
    <div className="card stack" style={{ gap: 10 }}>
      <div className="spread">
        <h2 style={{ margin: 0 }}>{r.data!.name}{r.data!.archived && <span className="chip" style={{ marginLeft: 8 }}>archivada</span>}</h2>
        <a className="btn" href={`#/rutinas/${r.id}`}>Editar</a>
      </div>
      {r.data!.notes && <p className="muted small" style={{ margin: 0 }}>{r.data!.notes}</p>}
      {r.data!.days.map((d, i) => (
        <div key={i} className="day-box">
          <div className="spread">
            <b>{d.name}</b>
            <button className="primary small-btn" onClick={() => start(r, i)}>Empezar</button>
          </div>
          <div className="small muted">{d.exercises.map((e) => `${exerciseById(e.exercise_id).name} ${e.sets}×${e.reps || "?"}`).join(" · ") || "Sin ejercicios"}</div>
        </div>
      ))}
    </div>
  );
}

const emptyRoutine = (): RoutineData => ({ name: "", notes: "", archived: false, days: [{ name: "Día A", exercises: [] }] });

function RoutineEditor({ item }: { item?: Item<RoutineData> }) {
  const { save, remove, exerciseById } = useData();
  const { go, toast } = useApp();
  const [d, setD] = useState<RoutineData>(() => structuredClone(item?.data ?? emptyRoutine()));
  const [pickFor, setPickFor] = useState<number | null>(null);
  const edit = (f: (x: RoutineData) => void) => setD((prev) => { const x = structuredClone(prev); f(x); return x; });

  const submit = () => {
    if (!d.name.trim()) return toast("Poné un nombre a la rutina");
    save<RoutineData>("routine", item?.id ?? newId(), d);
    toast("Rutina guardada");
    go("/rutinas");
  };

  return (
    <div className="stack">
      <div className="spread">
        <h1>{item ? "Editar rutina" : "Nueva rutina"}</h1>
        <div className="row">
          {item && <button className="danger" onClick={() => { if (confirm("¿Borrar la rutina? Los entrenamientos ya hechos se conservan.")) { remove("routine", item.id); go("/rutinas"); } }}>Borrar</button>}
          {item && <button onClick={() => edit((x) => { x.archived = !x.archived; })}>{d.archived ? "Desarchivar" : "Archivar"}</button>}
          <button onClick={() => go("/rutinas")}>Cancelar</button>
          <button className="primary" onClick={submit}>Guardar</button>
        </div>
      </div>
      <div className="card form">
        <label>Nombre<input value={d.name} placeholder="Ej.: Fuerza 3 días" onChange={(e) => edit((x) => { x.name = e.target.value; })} autoFocus={!item} /></label>
        <label className="full">Notas<textarea rows={2} value={d.notes} onChange={(e) => edit((x) => { x.notes = e.target.value; })} /></label>
      </div>

      {d.days.map((day, di) => (
        <div key={di} className="card stack" style={{ gap: 10 }}>
          <div className="spread">
            <input className="title-input" value={day.name} aria-label="Nombre del día" onChange={(e) => edit((x) => { x.days[di].name = e.target.value; })} />
            <div className="row" style={{ gap: 2 }}>
              <button className="ghost" aria-label="Subir día" disabled={di === 0} onClick={() => edit((x) => { [x.days[di - 1], x.days[di]] = [x.days[di], x.days[di - 1]]; })}>↑</button>
              <button className="ghost" aria-label="Bajar día" disabled={di === d.days.length - 1} onClick={() => edit((x) => { [x.days[di + 1], x.days[di]] = [x.days[di], x.days[di + 1]]; })}>↓</button>
              <button className="ghost danger" aria-label="Borrar día" onClick={() => confirm(`¿Borrar «${day.name}»?`) && edit((x) => { x.days.splice(di, 1); })}>✕</button>
            </div>
          </div>
          {day.exercises.length > 0 && (
            <div className="table-wrap">
              <table className="routine-table">
                <thead><tr><th>Ejercicio</th><th>Series</th><th>Reps</th><th>kg</th><th>Descanso</th><th /></tr></thead>
                <tbody>
                  {day.exercises.map((ex, ei) => (
                    <tr key={ei}>
                      <td>{exerciseById(ex.exercise_id).name}</td>
                      <td><NumInput label="Series" decimals={0} value={ex.sets} onChange={(v) => edit((x) => { x.days[di].exercises[ei].sets = v; })} /></td>
                      <td><input aria-label="Repeticiones" value={ex.reps} placeholder="8-12" onChange={(e) => edit((x) => { x.days[di].exercises[ei].reps = e.target.value; })} /></td>
                      <td><NumInput label="Peso sugerido" value={ex.weight} placeholder="—" onChange={(v) => edit((x) => { x.days[di].exercises[ei].weight = v; })} /></td>
                      <td>
                        <select aria-label="Descanso" value={ex.rest_sec} onChange={(e) => edit((x) => { x.days[di].exercises[ei].rest_sec = Number(e.target.value); })}>
                          {[0, 30, 45, 60, 90, 120, 150, 180, 240, 300].map((v) => <option key={v} value={v}>{v ? fmtClock(v) : "sin"}</option>)}
                        </select>
                      </td>
                      <td className="nowrap">
                        <button className="ghost" aria-label="Subir" disabled={ei === 0} onClick={() => edit((x) => { const e = x.days[di].exercises; [e[ei - 1], e[ei]] = [e[ei], e[ei - 1]]; })}>↑</button>
                        <button className="ghost danger" aria-label="Quitar" onClick={() => edit((x) => { x.days[di].exercises.splice(ei, 1); })}>✕</button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <button style={{ alignSelf: "flex-start" }} onClick={() => setPickFor(di)}>＋ Ejercicio</button>
        </div>
      ))}
      <button style={{ alignSelf: "flex-start" }} onClick={() => edit((x) => { x.days.push({ name: `Día ${String.fromCharCode(65 + x.days.length)}`, exercises: [] }); })}>＋ Agregar día</button>

      {pickFor !== null && (
        <ExercisePicker onClose={() => setPickFor(null)} onPick={(exId) => {
          edit((x) => { x.days[pickFor].exercises.push({ exercise_id: exId, sets: 3, reps: "10", weight: 0, rest_sec: 90, notes: "" }); });
          setPickFor(null);
        }} />
      )}
    </div>
  );
}
