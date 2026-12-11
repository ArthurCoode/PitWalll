"use client";

import { useMemo, useState } from "react";

import type { DriverInfo, GapPoint, StintBar } from "@/lib/api";
import { teamColor } from "@/lib/colors";
import { useElementWidth } from "@/lib/race/session-data";
import { Panel } from "./panel";

const H = 340;
const PAD = { left: 52, right: 56, top: 14, bottom: 26 };

type Scope = "top10" | "all";

/**
 * Evolução dos gaps ("race trace"): distância para o líder ao fim de cada volta, com o líder no topo.
 * Mostra ritmo, efeito do safety car, undercut funcionando e trens de DRS. Cores das equipes, como
 * nas transmissões; o segundo piloto de cada equipe usa linha tracejada, e cada linha leva a sigla na
 * ponta, então a identidade não depende só da cor.
 */
export function GapChart({
  gaps,
  stints,
  order,
  catalog,
  focus,
  onSelect,
}: {
  gaps: GapPoint[];
  stints: StintBar[];
  order: number[];
  catalog: Record<number, DriverInfo>;
  focus: number | null;
  onSelect: (driverNumber: number) => void;
}) {
  const [ref, width] = useElementWidth<HTMLDivElement>();
  const [scope, setScope] = useState<Scope>("top10");
  const [hover, setHover] = useState<{ driver: number; lap: number } | null>(null);

  const visible = useMemo(() => {
    const top = scope === "top10" ? order.slice(0, 10) : order;
    return new Set(focus != null ? [...top, focus] : top);
  }, [scope, order, focus]);

  const series = useMemo(() => {
    const byDriver = new Map<number, GapPoint[]>();
    for (const g of gaps) {
      if (!visible.has(g.driverNumber)) continue;
      byDriver.set(g.driverNumber, [...(byDriver.get(g.driverNumber) ?? []), g]);
    }
    return byDriver;
  }, [gaps, visible]);

  // Segundo piloto de cada equipe (pelo número) = linha tracejada.
  const dashed = useMemo(() => {
    const seen = new Map<string, number>();
    const result = new Set<number>();
    for (const d of Object.values(catalog).sort((a, b) => a.driverNumber - b.driverNumber)) {
      const team = d.teamName ?? String(d.driverNumber);
      if (seen.has(team)) result.add(d.driverNumber);
      else seen.set(team, d.driverNumber);
    }
    return result;
  }, [catalog]);

  const lastLap = Math.max(2, ...gaps.map((g) => g.lapNumber));
  const maxGap = Math.max(5, ...[...series.values()].flat().map((g) => g.gap));
  const plotW = Math.max(0, width - PAD.left - PAD.right);
  const plotH = H - PAD.top - PAD.bottom;
  const x = (lap: number) => PAD.left + ((lap - 1) / (lastLap - 1)) * plotW;
  const y = (gap: number) => PAD.top + (gap / maxGap) * plotH;
  const step = maxGap > 60 ? 20 : maxGap > 25 ? 10 : 5;
  const yTicks = Array.from({ length: Math.floor(maxGap / step) + 1 }, (_, i) => i * step);
  const lapStep = lastLap > 40 ? 10 : 5;
  const xTicks = [1, ...Array.from({ length: Math.floor(lastLap / lapStep) }, (_, i) => (i + 1) * lapStep)].filter((l) => l <= lastLap);

  // Paradas: o círculo vai na volta de entrada (a volta antes do novo stint).
  const pitLaps = useMemo(() => {
    const m = new Map<number, Set<number>>();
    for (const s of stints) if (s.stint > 1) m.set(s.driverNumber, (m.get(s.driverNumber) ?? new Set()).add(s.lapStart - 1));
    return m;
  }, [stints]);

  // Siglas na ponta das linhas, afastadas para não se sobreporem.
  const endLabels = useMemo(() => {
    const ends = [...series].map(([n, pts]) => ({ n, lap: pts.at(-1)!.lapNumber, y: y(pts.at(-1)!.gap) })).sort((a, b) => a.y - b.y);
    for (let i = 1; i < ends.length; i++) ends[i].y = Math.max(ends[i].y, ends[i - 1].y + 11);
    return ends;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [series, maxGap, plotW]);

  const highlighted = hover?.driver ?? focus;
  const hoverPoint = hover ? series.get(hover.driver)?.find((g) => g.lapNumber === hover.lap) : undefined;
  const hoverRank = hoverPoint ? gaps.filter((g) => g.lapNumber === hoverPoint.lapNumber && g.gap < hoverPoint.gap).length + 1 : null;

  return (
    <Panel
      title="Evolução dos gaps"
      meta="distância para o líder ao fim de cada volta"
      actions={
        <div className="flex rounded-md border border-line p-0.5" role="group" aria-label="Pilotos no gráfico">
          {(
            [
              ["top10", "10 primeiros"],
              ["all", "Todos"],
            ] as const
          ).map(([value, label]) => (
            <button
              key={value}
              type="button"
              aria-pressed={scope === value}
              onClick={() => setScope(value)}
              className={`rounded px-2 py-0.5 text-[11px] transition-colors ${scope === value ? "bg-surface-3 text-foreground" : "text-muted hover:text-foreground"}`}
            >
              {label}
            </button>
          ))}
        </div>
      }
    >
      <div className="p-4">
        <div className="min-h-5 font-mono text-[11px] text-muted" aria-live="off">
          {hoverPoint && hover ? (
            <span className="text-foreground">
              {catalog[hover.driver]?.acronym ?? hover.driver} · volta {hoverPoint.lapNumber} · P{hoverRank} ·{" "}
              {hoverPoint.gap === 0 ? "líder" : `+${hoverPoint.gap.toFixed(3)} s do líder`}
              {pitLaps.get(hover.driver)?.has(hoverPoint.lapNumber) && " · entrou nos boxes"}
            </span>
          ) : (
            "Linha subindo = ganhando tempo do líder; degrau para baixo = parada nos boxes (○). Clique numa linha para analisar o piloto."
          )}
        </div>
        <div ref={ref}>
          {width > 0 && gaps.length === 0 && <p className="py-16 text-center text-sm text-muted">O gráfico aparece depois da primeira volta.</p>}
          {width > 0 && gaps.length > 0 && (
            <svg
              width={width}
              height={H}
              className="block select-none"
              role="img"
              aria-label="Evolução da distância de cada piloto para o líder, volta a volta"
              onPointerMove={(e) => {
                const box = e.currentTarget.getBoundingClientRect();
                const px = e.clientX - box.left;
                const py = e.clientY - box.top;
                const lap = Math.round(((px - PAD.left) / plotW) * (lastLap - 1) + 1);
                let best: { driver: number; dist: number } | null = null;
                for (const [n, pts] of series) {
                  const p = pts.find((g) => g.lapNumber === lap);
                  if (!p) continue;
                  const dist = Math.abs(y(p.gap) - py);
                  if (!best || dist < best.dist) best = { driver: n, dist };
                }
                setHover(best && best.dist < 24 ? { driver: best.driver, lap } : null);
              }}
              onPointerLeave={() => setHover(null)}
              onClick={() => hover && onSelect(hover.driver)}
            >
              {yTicks.map((g) => (
                <g key={g}>
                  <line x1={PAD.left} x2={PAD.left + plotW} y1={y(g)} y2={y(g)} stroke="var(--line)" />
                  <text x={PAD.left - 6} y={y(g)} textAnchor="end" dominantBaseline="central" fontSize={10} fill="var(--muted)" className="font-mono">
                    {g === 0 ? "líder" : `+${g} s`}
                  </text>
                </g>
              ))}
              {xTicks.map((l) => (
                <text key={l} x={x(l)} y={H - 8} textAnchor="middle" fontSize={10} fill="var(--muted)" className="font-mono">
                  {l}
                </text>
              ))}
              {[...series]
                .sort(([a], [b]) => Number(a === highlighted) - Number(b === highlighted))
                .map(([n, pts]) => {
                  const color = teamColor(catalog[n]);
                  const strong = highlighted == null || highlighted === n;
                  return (
                    <g key={n} opacity={strong ? 1 : 0.28} style={{ transition: "opacity 150ms" }} className="cursor-pointer">
                      <polyline
                        points={pts.map((p) => `${x(p.lapNumber)},${y(p.gap)}`).join(" ")}
                        fill="none"
                        stroke={color}
                        strokeWidth={highlighted === n ? 3 : 2}
                        strokeDasharray={dashed.has(n) ? "5 3" : undefined}
                        strokeLinejoin="round"
                      />
                      {pts
                        .filter((p) => pitLaps.get(n)?.has(p.lapNumber))
                        .map((p) => (
                          <circle key={p.lapNumber} cx={x(p.lapNumber)} cy={y(p.gap)} r={4} fill="var(--surface)" stroke={color} strokeWidth={2} />
                        ))}
                    </g>
                  );
                })}
              {endLabels.map((l) => (
                <text
                  key={l.n}
                  x={x(l.lap) + 6}
                  y={l.y}
                  dominantBaseline="central"
                  fontSize={10}
                  fontWeight={600}
                  fill={highlighted == null || highlighted === l.n ? "var(--foreground)" : "var(--muted)"}
                  className="font-mono"
                >
                  {catalog[l.n]?.acronym ?? l.n}
                </text>
              ))}
              {hoverPoint && hover && (
                <g pointerEvents="none">
                  <line x1={x(hover.lap)} x2={x(hover.lap)} y1={PAD.top} y2={H - PAD.bottom} stroke="var(--foreground)" strokeOpacity={0.35} />
                  <circle cx={x(hover.lap)} cy={y(hoverPoint.gap)} r={5} fill={teamColor(catalog[hover.driver])} stroke="var(--surface)" strokeWidth={2} />
                </g>
              )}
            </svg>
          )}
        </div>
      </div>
    </Panel>
  );
}
