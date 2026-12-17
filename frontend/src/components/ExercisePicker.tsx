import { useMemo, useState } from "react";
import { MUSCLE_LABELS } from "../api";
import { useData } from "../data";
import { Modal } from "./Modal";

/** Buscador de ejercicios (catálogo + propios), con filtro por grupo muscular. */
export function ExercisePicker({ onPick, onClose }: { onPick: (id: string) => void; onClose: () => void }) {
  const { exercises } = useData();
  const [q, setQ] = useState("");
  const [muscle, setMuscle] = useState("");
  const list = useMemo(() => {
    const norm = (s: string) => s.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase();
    const nq = norm(q.trim());
    return exercises.filter((e) => (!muscle || e.muscle === muscle) && (!nq || norm(e.name).includes(nq)));
  }, [exercises, q, muscle]);
  const muscles = Array.from(new Set(exercises.map((e) => e.muscle)));

  return (
    <Modal title="Elegir ejercicio" onClose={onClose}>
      <div className="stack" style={{ gap: 10 }}>
        <input autoFocus placeholder="Buscar…" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Buscar ejercicio" />
        <div className="chips">
          <button className={"chip" + (muscle === "" ? " on" : "")} onClick={() => setMuscle("")}>Todos</button>
          {muscles.map((m) => (
            <button key={m} className={"chip" + (muscle === m ? " on" : "")} onClick={() => setMuscle(m)}>{MUSCLE_LABELS[m] ?? m}</button>
          ))}
        </div>
        <ul className="pick-list">
          {list.map((e) => (
            <li key={e.id}>
              <button onClick={() => onPick(e.id)}>
                <span>{e.name}{e.custom && <span className="chip" style={{ marginLeft: 6 }}>propio</span>}</span>
                <span className="muted small">{MUSCLE_LABELS[e.muscle] ?? e.muscle}</span>
              </button>
            </li>
          ))}
          {list.length === 0 && <li className="muted small" style={{ padding: 12 }}>No hay ejercicios con ese nombre. Podés crearlo en «Ejercicios».</li>}
        </ul>
      </div>
    </Modal>
  );
}
