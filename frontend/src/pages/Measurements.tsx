import { useState } from "react";
import { fmtDate, fmtNum, newId, today } from "../api";
import { useApp } from "../App";
import { useData } from "../data";
import type { MeasurementData } from "../types";
import { Chart } from "../components/Chart";
import { Modal } from "../components/Modal";
import { NumInput } from "../components/NumInput";

export function Measurements() {
  const { meta } = useApp();
  const { measurements } = useData();
  const [editing, setEditing] = useState<{ id: string; data: MeasurementData } | null>(null);
  const withData = meta.measure_types.filter((t) => measurements.some((m) => m.data!.values[t.key]));
  const [sel, setSel] = useState(withData[0]?.key ?? "peso");
  const type = meta.measure_types.find((t) => t.key === sel) ?? meta.measure_types[0];
  const points = measurements.filter((m) => m.data!.values[sel]).map((m) => ({ date: m.data!.date, value: m.data!.values[sel] })).reverse();

  const openNew = () => {
    // Si ya hay medidas de hoy, se editan esas.
    const t = measurements.find((m) => m.data!.date === today());
    setEditing(t ? { id: t.id, data: structuredClone(t.data!) } : { id: newId(), data: { date: today(), values: {}, notes: "" } });
  };

  return (
    <div className="stack">
      <div className="spread">
        <h1>Medidas</h1>
        <button className="primary" onClick={openNew}>＋ Cargar medidas</button>
      </div>
      {measurements.length === 0 ? <p className="muted">Registrá tu peso y medidas para ver cómo cambian con el entrenamiento.</p> : (
        <>
          <div className="card stack">
            <div className="chips">
              {withData.map((t) => <button key={t.key} className={"chip" + (sel === t.key ? " on" : "")} onClick={() => setSel(t.key)}>{t.label}</button>)}
            </div>
            <Chart kind="line" unit={type.unit} decimals={1} height={220} ariaLabel={`${type.label} en el tiempo`}
              series={[{ key: sel, label: type.label, color: "var(--series-1)", points }]} />
          </div>
          <div className="card table-wrap" style={{ padding: 0 }}>
            <table>
              <thead><tr><th>Fecha</th>{withData.map((t) => <th key={t.key} className="num">{t.label} ({t.unit})</th>)}<th /></tr></thead>
              <tbody>
                {measurements.map((m) => (
                  <tr key={m.id}>
                    <td>{fmtDate(m.data!.date)}</td>
                    {withData.map((t) => <td key={t.key} className="num">{m.data!.values[t.key] ? fmtNum(m.data!.values[t.key], 1) : ""}</td>)}
                    <td><button className="ghost" onClick={() => setEditing({ id: m.id, data: structuredClone(m.data!) })}>Editar</button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
      {editing && <MeasureForm initial={editing} onClose={() => setEditing(null)} />}
    </div>
  );
}

function MeasureForm({ initial, onClose }: { initial: { id: string; data: MeasurementData }; onClose: () => void }) {
  const { meta } = useApp();
  const { save, remove, measurements } = useData();
  const [d, setD] = useState(initial.data);
  const exists = measurements.some((m) => m.id === initial.id);
  return (
    <Modal title="Medidas" onClose={onClose}>
      <form className="form" onSubmit={(e) => {
        e.preventDefault();
        const values = Object.fromEntries(Object.entries(d.values).filter(([, v]) => v > 0));
        if (!Object.keys(values).length) return;
        save<MeasurementData>("measurement", initial.id, { ...d, values });
        onClose();
      }}>
        <label>Fecha<input type="date" value={d.date} max={today()} onChange={(e) => e.target.value && setD({ ...d, date: e.target.value })} required /></label>
        {meta.measure_types.map((t) => (
          <label key={t.key}>{t.label} ({t.unit})
            <NumInput label={t.label} value={d.values[t.key] ?? 0} onChange={(v) => setD({ ...d, values: { ...d.values, [t.key]: v } })} />
          </label>
        ))}
        <label className="full">Notas<input value={d.notes} onChange={(e) => setD({ ...d, notes: e.target.value })} /></label>
        <div className="row full" style={{ justifyContent: "flex-end" }}>
          {exists && <button type="button" className="danger" onClick={() => { if (confirm("¿Borrar estas medidas?")) { remove("measurement", initial.id); onClose(); } }}>Borrar</button>}
          <button type="button" onClick={onClose}>Cancelar</button>
          <button className="primary">Guardar</button>
        </div>
      </form>
    </Modal>
  );
}
