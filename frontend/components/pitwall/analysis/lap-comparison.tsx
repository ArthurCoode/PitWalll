import { lapTime } from "@/lib/format";
import { TYRES } from "@/lib/colors";
import type { LapStats, LapTelemetry } from "@/lib/telemetry";

interface Side {
  label: string;
  color: string;
  lap: LapTelemetry;
  stats: LapStats;
}

type Better = "lower" | "higher" | null;

interface Line {
  label: string;
  hint?: string;
  value: (s: Side) => number | null;
  format: (v: number) => string;
  /** Formato da diferença (comparada − referência). */
  diff?: (v: number) => string;
  better: Better;
}

const pct = (v: number) => `${Math.round(v * 100)}%`;
const secs = (v: number) => v.toFixed(3);
const signed = (digits: number, unit = "") => (v: number) => `${v > 0 ? "+" : ""}${v.toFixed(digits)}${unit}`;

const LINES: Line[] = [
  { label: "Tempo de volta", value: (s) => s.lap.seconds, format: lapTime, diff: signed(3), better: "lower" },
  { label: "Setor 1", value: (s) => s.lap.sector1, format: secs, diff: signed(3), better: "lower" },
  { label: "Setor 2", value: (s) => s.lap.sector2, format: secs, diff: signed(3), better: "lower" },
  { label: "Setor 3", value: (s) => s.lap.sector3, format: secs, diff: signed(3), better: "lower" },
  { label: "Velocidade máxima", value: (s) => s.stats.topSpeed, format: (v) => `${v} km/h`, diff: signed(0), better: "higher" },
  { label: "Velocidade mínima", hint: "A curva mais lenta da volta", value: (s) => s.stats.minSpeed, format: (v) => `${v} km/h`, diff: signed(0), better: "higher" },
  { label: "Acelerador a fundo", hint: "Parcela do tempo com acelerador ≥ 98%", value: (s) => s.stats.fullThrottle, format: pct, diff: (v) => `${v > 0 ? "+" : ""}${Math.round(v * 100)} p.p.`, better: null },
  { label: "Freando", hint: "Parcela do tempo com o freio acionado", value: (s) => s.stats.braking, format: pct, diff: (v) => `${v > 0 ? "+" : ""}${Math.round(v * 100)} p.p.`, better: null },
  { label: "DRS aberto", hint: "Parcela do tempo com a asa móvel aberta", value: (s) => s.stats.drsOpen, format: pct, diff: (v) => `${v > 0 ? "+" : ""}${Math.round(v * 100)} p.p.`, better: null },
  { label: "Trocas de marcha", value: (s) => s.stats.gearShifts, format: String, better: null },
  {
    label: "Tirada de pé (estimativa)",
    hint: "Trechos de 1 s ou mais sem acelerar nem frear acima de 200 km/h, antes de uma frenagem: sinal de economia de combustível, energia ou temperatura",
    value: (s) => s.stats.liftAndCoast,
    format: String,
    better: null,
  },
];

/** Leituras das duas voltas lado a lado. O melhor valor fica em destaque; a cor da equipe só marca a coluna. */
export function LapComparison({ reference, comparison }: { reference: Side; comparison: Side | null }) {
  const sides = comparison ? [reference, comparison] : [reference];
  const tyre = (s: Side) => {
    const t = s.lap.compound ? TYRES[s.lap.compound] : undefined;
    return t ? `${t.name}${s.lap.tyreAge != null ? ` · ${s.lap.tyreAge} v` : ""}` : "—";
  };
  return (
    <table className="w-full border-collapse text-xs">
      <thead>
        <tr className="text-left text-[10px] uppercase tracking-wider text-muted">
          <th className="py-1.5 font-medium">
            <span className="sr-only">Leitura</span>
          </th>
          {sides.map((s) => (
            <th key={s.label} className="py-1.5 text-right font-medium">
              <span className="inline-flex items-center gap-1.5">
                <span className="h-2.5 w-1 rounded-sm" style={{ background: s.color }} aria-hidden />
                <span className="text-foreground">{s.label}</span>
              </span>
            </th>
          ))}
          {comparison && <th className="py-1.5 pl-3 text-right font-medium">Δ</th>}
        </tr>
      </thead>
      <tbody className="font-mono tabular-nums">
        <tr className="border-t border-line/70">
          <th scope="row" className="py-1.5 text-left font-sans font-normal text-muted">
            Pneu
          </th>
          {sides.map((s) => (
            <td key={s.label} className="py-1.5 text-right font-sans">
              {tyre(s)}
            </td>
          ))}
          {comparison && <td />}
        </tr>
        {LINES.map((line) => {
          const values = sides.map(line.value);
          const valid = values.filter((v): v is number => v != null);
          const best =
            line.better && valid.length === 2 && valid[0] !== valid[1]
              ? line.better === "lower"
                ? Math.min(...valid)
                : Math.max(...valid)
              : null;
          const diff = comparison && values[0] != null && values[1] != null ? values[1] - values[0] : null;
          return (
            <tr key={line.label} className="border-t border-line/70">
              <th
                scope="row"
                className={`py-1.5 text-left font-sans font-normal text-muted ${line.hint ? "cursor-help underline decoration-muted/40 decoration-dotted underline-offset-2" : ""}`}
                title={line.hint}
              >
                {line.label}
              </th>
              {values.map((v, i) => (
                <td key={i} className={`py-1.5 text-right ${best != null && v === best ? "font-semibold text-foreground" : best != null ? "text-muted" : ""}`}>
                  {v == null ? "—" : line.format(v)}
                </td>
              ))}
              {comparison && (
                <td className="py-1.5 pl-3 text-right text-muted">{diff == null ? "—" : (line.diff ?? signed(0))(diff)}</td>
              )}
            </tr>
          );
        })}
      </tbody>
    </table>
  );
}
