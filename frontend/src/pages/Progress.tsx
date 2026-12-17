import { useMemo, useState } from "react";
import { fmtDate, fmtNum, MUSCLE_LABELS } from "../api";
import { useApp } from "../App";
import { useData } from "../data";
import { exerciseHistory, personalRecords, weekly } from "../stats";
import { Chart } from "../components/Chart";

type Metric = "e1rm" | "max" | "volume";
const METRICS: Record<Metric, string> = { e1rm: "1RM estimado", max: "Peso máximo", volume: "Volumen" };

export function Progress({ exerciseId }: { exerciseId?: string }) {
  const { workouts, exerciseById } = useData();
  const { go } = useApp();
  const [metric, setMetric] = useState<Metric>("e1rm");
  const prs = useMemo(() => personalRecords(workouts), [workouts]);
  const done = [...prs.keys()].map(exerciseById).sort((a, b) => a.name.localeCompare(b.name, "es"));
  const sel = exerciseId && prs.has(exerciseId) ? exerciseId : done[0]?.id;
  const hist = useMemo(() => (sel ? exerciseHistory(workouts, sel) : []), [workouts, sel]);
  const weeks = weekly(workouts, 12);

  if (!workouts.length) return <div className="stack"><h1>Progreso</h1><p className="muted">Cuando registres entrenamientos vas a ver acá tu evolución.</p></div>;

  const value = (p: (typeof hist)[number]) => (metric === "e1rm" ? p.bestE1rm : metric === "max" ? p.maxWeight : p.volume);
  const first = hist[0];
  const last = hist[hist.length - 1];

  return (
    <div className="stack">
      <h1>Progreso</h1>
      <div className="card stack">
        <div className="spread">
          <select value={sel} onChange={(e) => go(`/progreso/${e.target.value}`)} style={{ maxWidth: 360 }} aria-label="Ejercicio">
            {done.map((e) => <option key={e.id} value={e.id}>{e.name}</option>)}
          </select>
          <div className="seg" role="group" aria-label="Medida">
            {(Object.keys(METRICS) as Metric[]).map((m) => (
              <button key={m} className={metric === m ? "active" : ""} onClick={() => setMetric(m)}>{METRICS[m]}</button>
            ))}
          </div>
        </div>
        {hist.length > 0 && (
          <>
            <div className="tiles">
              <div className="tile"><div className="k">Mejor serie</div><div className="v">{fmtNum(prs.get(sel!)!.set.weight, 2)} kg × {prs.get(sel!)!.set.reps}</div><div className="d">{fmtDate(prs.get(sel!)!.date)}</div></div>
              <div className="tile"><div className="k">1RM estimado</div><div className="v">{fmtNum(prs.get(sel!)!.e1rm, 1)} kg</div><div className="d">fórmula de Epley</div></div>
              <div className="tile"><div className="k">Cambio</div><div className="v">{hist.length > 1 ? `${value(last) >= value(first) ? "+" : ""}${fmtNum(value(last) - value(first), 1)}` : "—"}</div><div className="d">{METRICS[metric].toLowerCase()} desde {fmtDate(first.date)}</div></div>
              <div className="tile"><div className="k">Sesiones</div><div className="v">{hist.length}</div><div className="d">{MUSCLE_LABELS[exerciseById(sel!).muscle]}</div></div>
            </div>
            <Chart kind={metric === "volume" ? "bar" : "line"} unit="kg" decimals={1} height={220}
              ariaLabel={`${METRICS[metric]} de ${exerciseById(sel!).name} por sesión`}
              series={[{ key: metric, label: METRICS[metric], color: "var(--series-1)", points: hist.map((p) => ({ date: p.date, value: value(p) })) }]} />
          </>
        )}
      </div>

      <div className="card">
        <h2>Volumen por semana</h2>
        <Chart kind="bar" unit="kg" ariaLabel="Volumen total por semana, últimas 12 semanas"
          series={[{ key: "v", label: "Volumen", color: "var(--series-1)", points: weeks.map((w) => ({ date: w.week, value: Math.round(w.volume) })) }]} />
      </div>

      <div className="card table-wrap" style={{ padding: 0 }}>
        <h2 style={{ padding: "18px 20px 0" }}>Récords personales</h2>
        <table>
          <thead><tr><th>Ejercicio</th><th className="num">Mejor serie</th><th className="num">1RM est.</th><th className="num">Peso máx.</th><th>Fecha</th></tr></thead>
          <tbody>
            {done.map((e) => {
              const p = prs.get(e.id)!;
              return (
                <tr key={e.id}>
                  <td><a href={`#/progreso/${e.id}`}>{e.name}</a></td>
                  <td className="num">{fmtNum(p.set.weight, 2)} × {p.set.reps}</td>
                  <td className="num">{fmtNum(p.e1rm, 1)}</td>
                  <td className="num">{fmtNum(p.maxWeight, 2)}</td>
                  <td className="muted">{fmtDate(p.date)}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </div>
  );
}
