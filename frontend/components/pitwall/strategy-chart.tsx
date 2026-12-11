"use client";

import { useState } from "react";

import type { DriverInfo, StintBar } from "@/lib/api";
import { teamColor, TYRES } from "@/lib/colors";
import { useElementWidth } from "@/lib/race/session-data";
import { Panel } from "./panel";

const ROW = 20;
const BAR = 12;
const LEFT = 64;
const RIGHT = 12;
const TOP = 18;

/**
 * Estratégia de pneus de todo o grid até a volta atual: um stint por barra, na cor do composto (a
 * letra vai dentro da barra quando cabe, e o tooltip diz tudo). Linhas na ordem da classificação.
 */
export function StrategyChart({
  stints,
  order,
  catalog,
  totalLaps,
  leaderLap,
  focus,
  onSelect,
}: {
  stints: StintBar[];
  order: number[];
  catalog: Record<number, DriverInfo>;
  totalLaps: number | null;
  leaderLap: number | null;
  focus: number | null;
  onSelect: (driverNumber: number) => void;
}) {
  const [ref, width] = useElementWidth<HTMLDivElement>();
  const [hover, setHover] = useState<StintBar | null>(null);
  const laps = totalLaps ?? Math.max(1, ...stints.map((s) => s.lapEnd));
  const plotW = Math.max(0, width - LEFT - RIGHT);
  const x = (lap: number) => LEFT + ((lap - 1) / laps) * plotW;
  const byDriver = new Map<number, StintBar[]>();
  for (const s of stints) byDriver.set(s.driverNumber, [...(byDriver.get(s.driverNumber) ?? []), s]);
  const rows = order.filter((n) => byDriver.has(n));
  const height = TOP + rows.length * ROW + 22;
  const compounds = [...new Set(stints.map((s) => s.compound).filter((c): c is string => !!c && !!TYRES[c]))];
  const ticks = Array.from({ length: Math.floor(laps / 10) + 1 }, (_, i) => Math.max(1, i * 10)).filter((l) => l <= laps);

  return (
    <Panel
      title="Estratégia de pneus"
      meta="stints de cada piloto até a volta atual"
      actions={
        <span className="flex flex-wrap items-center gap-3 text-xs text-muted">
          {compounds.map((c) => (
            <span key={c} className="flex items-center gap-1.5">
              <span className="size-2.5 rounded-sm" style={{ background: TYRES[c].color }} aria-hidden />
              {TYRES[c].name}
            </span>
          ))}
        </span>
      }
    >
      <div className="p-4">
        <div className="min-h-5 font-mono text-[11px] text-muted" aria-live="off">
          {hover ? (
            <span className="text-foreground">
              {catalog[hover.driverNumber]?.acronym ?? hover.driverNumber} · stint {hover.stint} ·{" "}
              {hover.compound ? (TYRES[hover.compound]?.name ?? hover.compound) : "composto desconhecido"} · voltas {hover.lapStart}–{hover.lapEnd} (
              {hover.lapEnd - hover.lapStart + 1}) · {hover.tyreAgeAtStart ? `pneu usado (${hover.tyreAgeAtStart} voltas no início)` : "pneu novo"}
            </span>
          ) : (
            "Passe o mouse numa barra para ver o stint; clique num piloto para analisá-lo."
          )}
        </div>
        <div ref={ref} className="overflow-hidden">
          {width > 0 && rows.length === 0 && <p className="py-8 text-center text-sm text-muted">A estratégia aparece depois da primeira volta.</p>}
          {width > 0 && rows.length > 0 && (
            <svg width={width} height={height} className="block" role="img" aria-label="Estratégia de pneus por piloto">
              {ticks.map((lap) => (
                <g key={lap}>
                  <line x1={x(lap)} x2={x(lap)} y1={TOP - 4} y2={height - 20} stroke="var(--line)" />
                  <text x={x(lap)} y={height - 6} textAnchor="middle" fontSize={10} fill="var(--muted)" className="font-mono">
                    {lap}
                  </text>
                </g>
              ))}
              {rows.map((n, i) => {
                const y = TOP + i * ROW;
                const info = catalog[n];
                const focused = focus === n;
                return (
                  <g key={n} className="cursor-pointer" onClick={() => onSelect(n)} opacity={focus != null && !focused ? 0.55 : 1}>
                    {focused && <rect x={0} y={y - 2} width={width} height={ROW} rx={3} fill="var(--surface-2)" />}
                    <rect x={4} y={y + (ROW - BAR) / 2 - 2} width={3} height={BAR} rx={1} fill={teamColor(info)} />
                    <text x={12} y={y + ROW / 2 - 2} dominantBaseline="central" fontSize={11} fontWeight={600} fill="var(--foreground)" className="font-mono">
                      {info?.acronym ?? n}
                    </text>
                    {(byDriver.get(n) ?? []).map((s) => {
                      const tyre = s.compound ? TYRES[s.compound] : undefined;
                      const x0 = x(s.lapStart);
                      // 2 px de respiro entre stints; o fim do stint é a borda direita da última volta.
                      const w = Math.max(2, x(s.lapEnd + 1) - x0 - 2);
                      return (
                        <g key={s.stint} onMouseEnter={() => setHover(s)} onMouseLeave={() => setHover(null)}>
                          <rect x={x0} y={y + (ROW - BAR) / 2 - 2} width={w} height={BAR} rx={3} fill={tyre?.color ?? "var(--muted)"} opacity={hover && hover !== s ? 0.7 : 1} />
                          {w > 16 && (
                            <text x={x0 + 5} y={y + ROW / 2 - 2} dominantBaseline="central" fontSize={9} fontWeight={700} fill="var(--background)" className="pointer-events-none font-mono">
                              {tyre?.letter ?? "?"}
                            </text>
                          )}
                        </g>
                      );
                    })}
                  </g>
                );
              })}
              {leaderLap != null && (
                <g pointerEvents="none">
                  <line x1={x(Math.min(leaderLap, laps))} x2={x(Math.min(leaderLap, laps))} y1={TOP - 8} y2={height - 20} stroke="var(--accent)" strokeWidth={1.5} />
                  <text x={x(Math.min(leaderLap, laps))} y={TOP - 10} textAnchor="middle" fontSize={10} fill="var(--foreground)" className="font-mono">
                    V{leaderLap}
                  </text>
                </g>
              )}
            </svg>
          )}
        </div>
      </div>
    </Panel>
  );
}
