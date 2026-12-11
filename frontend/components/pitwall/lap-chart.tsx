"use client";

import { useState } from "react";

import { lapTime } from "@/lib/format";

export interface ChartLap {
  lapNumber: number;
  seconds: number;
  stint: number | null;
  compound: string | null;
  pitOutLap: boolean;
}

const TYRE: Record<string, { color: string; letter: string; name: string }> = {
  SOFT: { color: "var(--tyre-soft)", letter: "S", name: "Macio" },
  MEDIUM: { color: "var(--tyre-medium)", letter: "M", name: "Médio" },
  HARD: { color: "var(--tyre-hard)", letter: "H", name: "Duro" },
  INTERMEDIATE: { color: "var(--tyre-inter)", letter: "I", name: "Intermediário" },
  WET: { color: "var(--tyre-wet)", letter: "W", name: "Chuva" },
};

const W = 360;
const H = 170;
const PAD = { top: 10, right: 10, bottom: 22, left: 44 };

/**
 * Tempos de volta por stint. Uma linha por stint, na cor do composto (convenção de corrida); a letra
 * do composto vai na legenda e no tooltip, então a identidade não depende só da cor.
 *
 * Voltas muito lentas (safety car, entrada nos boxes) achatariam o resto; o eixo vai até a mediana
 * + 4 s e elas ficam presas no topo, marcadas com um anel vazio, com o tempo real no tooltip.
 */
export function LapChart({ laps }: { laps: ChartLap[] }) {
  const [hover, setHover] = useState<ChartLap | null>(null);
  if (laps.length < 2) {
    return <p className="py-8 text-center text-sm text-muted">Poucas voltas para o gráfico.</p>;
  }
  const times = laps.map((l) => l.seconds).sort((a, b) => a - b);
  const median = times[Math.floor(times.length / 2)];
  const yMin = Math.floor(times[0] - 0.5);
  const yMax = Math.ceil(Math.min(times[times.length - 1], median + 4) + 0.3);
  const xMin = laps[0].lapNumber;
  const xMax = Math.max(laps[laps.length - 1].lapNumber, xMin + 1);
  const x = (lap: number) => PAD.left + ((lap - xMin) / (xMax - xMin)) * (W - PAD.left - PAD.right);
  const y = (s: number) => PAD.top + (1 - (Math.min(s, yMax) - yMin) / (yMax - yMin)) * (H - PAD.top - PAD.bottom);

  const stints = new Map<number, ChartLap[]>();
  for (const lap of laps) {
    const key = lap.stint ?? 0;
    stints.set(key, [...(stints.get(key) ?? []), lap]);
  }
  const step = Math.max(1, Math.round((yMax - yMin) / 3));
  const ticks: number[] = [];
  for (let s = yMin; s <= yMax; s += step) ticks.push(s);

  return (
    <figure>
      <svg viewBox={`0 0 ${W} ${H}`} className="block h-auto w-full" role="img" aria-label="Tempos de volta por stint">
        {ticks.map((s) => (
          <g key={s}>
            <line x1={PAD.left} x2={W - PAD.right} y1={y(s)} y2={y(s)} stroke="var(--line)" strokeWidth={1} />
            <text x={PAD.left - 6} y={y(s)} textAnchor="end" dominantBaseline="central" fontSize={9} fill="var(--muted)" className="font-mono">
              {lapTime(s).replace(/\.000$/, "")}
            </text>
          </g>
        ))}
        <text x={PAD.left} y={H - 6} fontSize={9} fill="var(--muted)" className="font-mono">
          volta {xMin}
        </text>
        <text x={W - PAD.right} y={H - 6} textAnchor="end" fontSize={9} fill="var(--muted)" className="font-mono">
          volta {xMax}
        </text>
        {[...stints].map(([stint, list]) => {
          const tyre = TYRE[list[0].compound ?? ""];
          const color = tyre?.color ?? "var(--muted)";
          return (
            <g key={stint}>
              <polyline
                points={list.map((l) => `${x(l.lapNumber)},${y(l.seconds)}`).join(" ")}
                fill="none"
                stroke={color}
                strokeWidth={2}
                strokeLinejoin="round"
                strokeLinecap="round"
              />
              {list.map((l) => {
                const clipped = l.seconds > yMax;
                return (
                  <circle
                    key={l.lapNumber}
                    cx={x(l.lapNumber)}
                    cy={y(l.seconds)}
                    r={hover?.lapNumber === l.lapNumber ? 5 : 3.5}
                    fill={clipped ? "var(--surface)" : color}
                    stroke={clipped ? color : "var(--surface)"}
                    strokeWidth={2}
                  />
                );
              })}
            </g>
          );
        })}
        {/* Alvos de hover maiores que as marcas: uma faixa vertical por volta. */}
        {laps.map((l) => (
          <rect
            key={l.lapNumber}
            x={x(l.lapNumber) - (W - PAD.left - PAD.right) / (xMax - xMin) / 2}
            y={PAD.top}
            width={(W - PAD.left - PAD.right) / (xMax - xMin)}
            height={H - PAD.top - PAD.bottom}
            fill="transparent"
            onMouseEnter={() => setHover(l)}
            onMouseLeave={() => setHover(null)}
          />
        ))}
        {hover && (
          <line x1={x(hover.lapNumber)} x2={x(hover.lapNumber)} y1={PAD.top} y2={H - PAD.bottom} stroke="var(--muted)" strokeWidth={1} pointerEvents="none" />
        )}
      </svg>
      <figcaption className="mt-1 flex min-h-5 flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted">
        {hover ? (
          <span className="font-mono text-foreground">
            Volta {hover.lapNumber}: {lapTime(hover.seconds)}
            {hover.compound && ` · ${TYRE[hover.compound]?.name ?? hover.compound}`}
            {hover.pitOutLap && " · saída dos boxes"}
          </span>
        ) : (
          [...stints].map(([stint, list]) => {
            const tyre = TYRE[list[0].compound ?? ""];
            return (
              <span key={stint} className="flex items-center gap-1.5">
                <span className="h-0.5 w-3 rounded" style={{ background: tyre?.color ?? "var(--muted)" }} />
                Stint {stint || "?"} · {tyre ? `${tyre.name} (${tyre.letter})` : "?"}
              </span>
            );
          })
        )}
      </figcaption>
    </figure>
  );
}
