"use client";

import { useMemo, useState } from "react";

import { useElementWidth } from "@/lib/race/session-data";
import { deltaSeries, interpolate, type Trace } from "@/lib/telemetry";

export interface TraceSeries {
  trace: Trace;
  color: string;
  label: string;
}

type Channel = "delta" | "speed" | "throttle" | "brake" | "drs" | "gear" | "rpm";

interface Row {
  channel: Channel;
  label: string;
  height: number;
  /** Faixa do eixo y; `null` = calculada dos dados. */
  domain: [number, number] | null;
  ticks?: number[];
}

const ROWS: Row[] = [
  { channel: "delta", label: "Δ tempo (s)", height: 84, domain: null },
  { channel: "speed", label: "Velocidade (km/h)", height: 168, domain: null },
  { channel: "throttle", label: "Acelerador (%)", height: 64, domain: [0, 100], ticks: [0, 100] },
  { channel: "brake", label: "Freio", height: 30, domain: [0, 1] },
  { channel: "drs", label: "DRS aberto", height: 30, domain: [0, 1] },
  { channel: "gear", label: "Marcha", height: 64, domain: [1, 8], ticks: [2, 4, 6, 8] },
  { channel: "rpm", label: "RPM", height: 64, domain: null },
];

const PAD = { left: 52, right: 14, top: 34, gap: 24, bottom: 24 };

function niceTicks(min: number, max: number, count = 3): number[] {
  const step = (max - min) / count;
  const magnitude = 10 ** Math.floor(Math.log10(step || 1));
  const nice = [1, 2, 2.5, 5, 10].map((m) => m * magnitude).find((m) => m >= step) ?? step;
  const ticks: number[] = [];
  for (let v = Math.ceil(min / nice) * nice; v <= max + 1e-9; v += nice) ticks.push(Number(v.toFixed(6)));
  return ticks;
}

function channelValues(trace: Trace, channel: Channel): number[] {
  switch (channel) {
    case "speed":
      return trace.speed;
    case "throttle":
      return trace.throttle;
    case "gear":
      return trace.gear;
    case "rpm":
      return trace.rpm;
    case "brake":
      return trace.brake.map(Number);
    case "drs":
      return trace.drs.map(Number);
    default:
      return [];
  }
}

/**
 * Traços de telemetria empilhados com eixo x comum: a distância na volta de referência. A volta
 * comparada é alinhada pela fração percorrida. Um cursor único percorre todos os canais, como nas
 * ferramentas de análise das equipes.
 */
export function TelemetryTraces({
  reference,
  comparison,
  sectorMarks,
}: {
  reference: TraceSeries;
  comparison: TraceSeries | null;
  sectorMarks: number[];
}) {
  const [ref, width] = useElementWidth<HTMLDivElement>();
  const [hover, setHover] = useState<number | null>(null);
  const length = reference.trace.length;
  const plotW = Math.max(0, width - PAD.left - PAD.right);
  const x = (meters: number) => PAD.left + (meters / length) * plotW;
  const series = comparison ? [reference, comparison] : [reference];

  const delta = useMemo(
    () => (comparison ? deltaSeries(reference.trace, comparison.trace, 400) : null),
    [reference.trace, comparison],
  );

  const layout = useMemo(() => {
    const rows = ROWS.filter((r) => r.channel !== "delta" || delta);
    const tops: number[] = [];
    for (let i = 0, top = PAD.top; i < rows.length; i++) {
      tops.push(top);
      top += rows[i].height + PAD.gap;
    }
    return rows.map((row, index) => {
      let domain = row.domain;
      if (!domain) {
        if (row.channel === "delta" && delta) {
          const extent = Math.max(0.1, ...delta.delta.map(Math.abs));
          domain = [-extent * 1.1, extent * 1.1];
        } else {
          const values = series.flatMap((s) => channelValues(s.trace, row.channel));
          const lo = Math.min(...values);
          const hi = Math.max(...values);
          domain = [row.channel === "speed" ? Math.max(0, Math.floor(lo / 20) * 20 - 20) : lo * 0.95, hi * 1.03];
        }
      }
      return { ...row, top: tops[index], domain };
    });
    // series muda quando reference/comparison mudam
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [reference, comparison, delta]);
  const height = (layout.at(-1)?.top ?? 0) + (layout.at(-1)?.height ?? 0) + PAD.bottom;

  const paths = useMemo(() => {
    if (plotW <= 0) return null;
    return layout.map((row) => {
      const y = (v: number) => row.top + (1 - (v - row.domain[0]) / (row.domain[1] - row.domain[0])) * row.height;
      if (row.channel === "delta" && delta) {
        const d = delta.fraction.map((f, i) => `${i ? "L" : "M"}${(PAD.left + f * plotW).toFixed(1)} ${y(delta.delta[i]).toFixed(1)}`).join("");
        return { row, lines: [{ d, color: "var(--accent)" }], bands: [], zero: y(0) };
      }
      if (row.channel === "brake" || row.channel === "drs") {
        // Faixas: uma linha por piloto; cada trecho ativo vira um retângulo.
        const laneH = (row.height - 4) / series.length;
        const bands = series.flatMap((s, lane) => {
          const active = row.channel === "brake" ? s.trace.brake : s.trace.drs;
          const rects: { x: number; w: number; y: number; h: number; color: string }[] = [];
          let start: number | null = null;
          s.trace.d.forEach((meters, i) => {
            const pos = (meters / s.trace.length) * length;
            if (active[i] && start == null) start = pos;
            if ((!active[i] || i === active.length - 1) && start != null) {
              rects.push({ x: x(start), w: Math.max(1.5, x(pos) - x(start)), y: row.top + 2 + lane * laneH, h: laneH - 2, color: s.color });
              start = null;
            }
          });
          return rects;
        });
        return { row, lines: [], bands, zero: null };
      }
      const step = row.channel === "gear";
      const lines = series.map((s) => {
        const values = channelValues(s.trace, row.channel);
        let d = "";
        s.trace.d.forEach((meters, i) => {
          const px = x((meters / s.trace.length) * length).toFixed(1);
          const py = y(values[i]).toFixed(1);
          if (i === 0) d += `M${px} ${py}`;
          else if (step) d += `H${px}V${py}`;
          else d += `L${px} ${py}`;
        });
        return { d, color: s.color };
      });
      return { row, lines, bands: [], zero: null };
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [layout, plotW]);

  const readout = hover == null ? null : readoutAt(hover, reference, comparison, delta);

  return (
    <div className="min-w-0">
      <div className="flex min-h-6 flex-wrap items-center gap-x-5 gap-y-1 px-1 font-mono text-[11px] tabular-nums text-muted" aria-live="off">
        {readout ? (
          <>
            <span className="text-foreground">{Math.round(readout.meters).toLocaleString("pt-BR")} m</span>
            {readout.values.map((v) => (
              <span key={v.label} className="flex items-center gap-1.5">
                <span className="h-0.5 w-3 rounded" style={{ background: v.color }} aria-hidden />
                <span className="text-foreground">{v.label}</span> {v.speed} km/h · {v.throttle}% · {v.gear}ª
                {v.brake && " · freio"}
                {v.drs && " · DRS"}
              </span>
            ))}
            {readout.delta != null && (
              <span>
                Δ <span className="text-foreground">{readout.delta >= 0 ? "+" : ""}{readout.delta.toFixed(3)} s</span>
              </span>
            )}
          </>
        ) : (
          series.map((s) => (
            <span key={s.label} className="flex items-center gap-1.5">
              <span className="h-0.5 w-3 rounded" style={{ background: s.color }} aria-hidden />
              <span className="text-foreground">{s.label}</span>
            </span>
          ))
        )}
        {!readout && delta && comparison && (
          <span className="flex items-center gap-1.5">
            <span className="h-0.5 w-3 rounded bg-accent" aria-hidden />
            Δ tempo · acima de zero: {comparison.label.split(" ")[0]} atrás de {reference.label.split(" ")[0]}
          </span>
        )}
      </div>
      <div ref={ref} className="relative">
        {width > 0 && paths && (
          <svg
            width={width}
            height={height}
            className="block touch-none select-none"
            role="img"
            aria-label={`Telemetria da volta: ${series.map((s) => s.label).join(" contra ")}`}
            onPointerMove={(e) => {
              const box = e.currentTarget.getBoundingClientRect();
              const meters = ((e.clientX - box.left - PAD.left) / plotW) * length;
              setHover(meters >= 0 && meters <= length ? meters : null);
            }}
            onPointerLeave={() => setHover(null)}
          >
            {/* Setores: linhas tracejadas atravessando todos os canais. */}
            {sectorMarks.map((m, i) => (
              <g key={i}>
                <line x1={x(m)} x2={x(m)} y1={PAD.top - 20} y2={height - PAD.bottom} stroke="var(--line-strong)" strokeDasharray="3 4" />
              </g>
            ))}
            {[0, ...sectorMarks].map((m, i) => (
              <text key={i} x={x(m) + 4} y={PAD.top - 22} fontSize={10} fill="var(--muted)" className="font-mono">
                S{i + 1}
              </text>
            ))}
            {paths.map(({ row, lines, bands, zero }) => (
              <g key={row.channel}>
                <rect x={PAD.left} y={row.top} width={plotW} height={row.height} fill="var(--background)" opacity={0.35} rx={3} />
                <text x={PAD.left} y={row.top - 7} fontSize={10} fill="var(--muted)">
                  {row.label}
                </text>
                {row.channel !== "brake" && row.channel !== "drs" &&
                  (row.ticks ?? niceTicks(row.domain[0], row.domain[1], row.channel === "speed" ? 4 : 2)).map((v) => {
                    const ty = row.top + (1 - (v - row.domain[0]) / (row.domain[1] - row.domain[0])) * row.height;
                    if (ty < row.top - 1 || ty > row.top + row.height + 1) return null;
                    return (
                      <g key={v}>
                        <line x1={PAD.left} x2={PAD.left + plotW} y1={ty} y2={ty} stroke="var(--line)" strokeWidth={1} />
                        <text x={PAD.left - 6} y={ty} textAnchor="end" dominantBaseline="central" fontSize={10} fill="var(--muted)" className="font-mono">
                          {row.channel === "rpm" ? `${(v / 1000).toFixed(0)}k` : row.channel === "delta" ? (v > 0 ? `+${v}` : v) : v}
                        </text>
                      </g>
                    );
                  })}
                {zero != null && <line x1={PAD.left} x2={PAD.left + plotW} y1={zero} y2={zero} stroke="var(--muted)" strokeWidth={1} />}
                {bands.map((b, i) => (
                  <rect key={i} x={b.x} y={b.y} width={b.w} height={b.h} rx={1.5} fill={b.color} opacity={0.85} />
                ))}
                {lines.map((l, i) => (
                  <path key={i} d={l.d} fill="none" stroke={l.color} strokeWidth={row.channel === "speed" || row.channel === "delta" ? 2 : 1.5} strokeLinejoin="round" />
                ))}
              </g>
            ))}
            {/* Eixo de distância */}
            {niceTicks(0, length, Math.max(2, Math.floor(plotW / 110))).map((m) => (
              <text key={m} x={x(m)} y={height - 8} textAnchor="middle" fontSize={10} fill="var(--muted)" className="font-mono">
                {m === 0 ? "0" : `${(m / 1000).toLocaleString("pt-BR", { maximumFractionDigits: 1 })} km`}
              </text>
            ))}
            {hover != null && (
              <line x1={x(hover)} x2={x(hover)} y1={PAD.top} y2={height - PAD.bottom} stroke="var(--foreground)" strokeOpacity={0.5} pointerEvents="none" />
            )}
          </svg>
        )}
      </div>
    </div>
  );
}

function readoutAt(meters: number, reference: TraceSeries, comparison: TraceSeries | null, delta: { fraction: number[]; delta: number[] } | null) {
  const fraction = meters / reference.trace.length;
  const values = [reference, ...(comparison ? [comparison] : [])].map((s) => {
    const at = fraction * s.trace.length;
    const i = Math.max(0, s.trace.d.findIndex((d) => d >= at) - 1);
    return {
      label: s.label.split(" ")[0],
      color: s.color,
      speed: Math.round(interpolate(s.trace.d, s.trace.speed, at)),
      throttle: Math.round(interpolate(s.trace.d, s.trace.throttle, at)),
      gear: s.trace.gear[i],
      brake: s.trace.brake[i],
      drs: s.trace.drs[i],
    };
  });
  return { meters, values, delta: delta ? interpolate(delta.fraction, delta.delta, fraction) : null };
}
