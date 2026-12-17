import { useMemo, useState } from "react";
import { EQUIPMENT_LABELS, MUSCLE_LABELS, newId } from "../api";
import { useApp } from "../App";
import { useData } from "../data";
import { Modal } from "../components/Modal";
import type { Exercise, ExerciseData } from "../types";

export function Exercises() {
  const { exercises, workouts } = useData();
  const { meta } = useApp();
  const [q, setQ] = useState("");
  const [muscle, setMuscle] = useState("");
  const [editing, setEditing] = useState<Exercise | "new" | null>(null);

  const used = useMemo(() => {
    const m = new Map<string, number>();
    for (const w of workouts) for (const e of w.data!.exercises) m.set(e.exercise_id, (m.get(e.exercise_id) ?? 0) + 1);
    return m;
  }, [workouts]);

  const norm = (s: string) => s.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase();
  const list = exercises.filter((e) => (!muscle || e.muscle === muscle) && (!q || norm(e.name).includes(norm(q))));

  return (
    <div className="stack">
      <div className="spread">
        <h1>Ejercicios</h1>
        <button className="primary" onClick={() => setEditing("new")}>＋ Ejercicio propio</button>
      </div>
      <div className="row">
        <input placeholder="Buscar…" value={q} onChange={(e) => setQ(e.target.value)} style={{ maxWidth: 280 }} aria-label="Buscar" />
        <select value={muscle} onChange={(e) => setMuscle(e.target.value)} style={{ width: "auto" }} aria-label="Grupo muscular">
          <option value="">Todos los grupos</option>
          {meta.muscles.map((m) => <option key={m} value={m}>{MUSCLE_LABELS[m] ?? m}</option>)}
        </select>
      </div>
      <div className="card table-wrap" style={{ padding: 0 }}>
        <table>
          <thead><tr><th>Ejercicio</th><th>Grupo</th><th>Equipo</th><th className="num">Veces hecho</th><th /></tr></thead>
          <tbody>
            {list.map((e) => (
              <tr key={e.id}>
                <td>{e.name}{e.custom && <span className="chip" style={{ marginLeft: 6 }}>propio</span>}</td>
                <td>{MUSCLE_LABELS[e.muscle] ?? e.muscle}</td>
                <td className="muted">{EQUIPMENT_LABELS[e.equipment] ?? e.equipment}</td>
                <td className="num">{used.get(e.id) ? <a href={`#/progreso/${e.id}`}>{used.get(e.id)}</a> : "—"}</td>
                <td>{e.custom && <button className="ghost" onClick={() => setEditing(e)}>Editar</button>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {editing && <ExerciseForm ex={editing === "new" ? null : editing} used={editing !== "new" && !!used.get(editing.id)} onClose={() => setEditing(null)} />}
    </div>
  );
}

function ExerciseForm({ ex, used, onClose }: { ex: Exercise | null; used: boolean; onClose: () => void }) {
  const { save, remove } = useData();
  const { meta } = useApp();
  const [d, setD] = useState<ExerciseData>({ name: ex?.name ?? "", muscle: ex?.muscle ?? "pecho", equipment: ex?.equipment ?? "mancuernas", notes: ex?.notes ?? "" });
  return (
    <Modal title={ex ? "Editar ejercicio" : "Nuevo ejercicio"} onClose={onClose}>
      <form className="form" onSubmit={(e) => { e.preventDefault(); if (!d.name.trim()) return; save<ExerciseData>("exercise", ex?.id ?? newId(), d); onClose(); }}>
        <label className="full">Nombre<input value={d.name} onChange={(e) => setD({ ...d, name: e.target.value })} required autoFocus /></label>
        <label>Grupo muscular
          <select value={d.muscle} onChange={(e) => setD({ ...d, muscle: e.target.value })}>
            {meta.muscles.map((m) => <option key={m} value={m}>{MUSCLE_LABELS[m] ?? m}</option>)}
          </select>
        </label>
        <label>Equipo
          <select value={d.equipment} onChange={(e) => setD({ ...d, equipment: e.target.value })}>
            {meta.equipment.map((m) => <option key={m} value={m}>{EQUIPMENT_LABELS[m] ?? m}</option>)}
          </select>
        </label>
        <label className="full">Notas<textarea rows={2} value={d.notes} onChange={(e) => setD({ ...d, notes: e.target.value })} /></label>
        <div className="row full" style={{ justifyContent: "flex-end" }}>
          {ex && <button type="button" className="danger" onClick={() => {
            if (confirm(used ? "Este ejercicio está en tu historial: ahí va a figurar como «Ejercicio borrado». ¿Borrarlo igual?" : "¿Borrar el ejercicio?")) { remove("exercise", ex.id); onClose(); }
          }}>Borrar</button>}
          <button type="button" onClick={onClose}>Cancelar</button>
          <button className="primary">Guardar</button>
        </div>
      </form>
    </Modal>
  );
}
