import { memo } from "react";

import { useRaceStore } from "@/lib/race/store";

import type { DriverInfo } from "@/lib/api";
import { gap, lapTime } from "@/lib/format";
import { standings, type Move, type RaceState } from "@/lib/race/reducer";
import type { DriverState } from "@/lib/race/types";

const TYRES: Record<string, { letter: string; color: string; name: string }> = {
  SOFT: { letter: "S", color: "var(--tyre-soft)", name: "macio" },
  MEDIUM: { letter: "M", color: "var(--tyre-medium)", name: "médio" },
  HARD: { letter: "H", color: "var(--tyre-hard)", name: "duro" },
  INTERMEDIATE: { letter: "I", color: "var(--tyre-inter)", name: "intermediário" },
  WET: { letter: "W", color: "var(--tyre-wet)", name: "chuva" },
};

export function Leaderboard({ race, drivers }: { race: RaceState; drivers: Record<number, DriverInfo> }) {
  const rows = standings(race.drivers);
  const sessionBest = Math.min(...rows.map((d) => d.bestLap ?? Infinity));
  const focus = useRaceStore((s) => s.focus);
  const toggleFocus = useRaceStore((s) => s.toggleFocus);

  return (
    <div className="overflow-x-auto rounded-lg border border-line bg-surface">
      <table className="w-full min-w-[640px] border-collapse text-sm">
        <thead>
          <tr className="border-b border-line text-left text-[11px] uppercase tracking-wider text-muted">
            <th className="w-12 py-2 pl-4 font-medium">Pos</th>
            <th className="py-2 font-medium">Piloto</th>
            <th className="py-2 text-right font-medium">Líder</th>
            <th className="py-2 text-right font-medium">Intervalo</th>
            <th className="py-2 pl-6 font-medium">Pneu</th>
            <th className="py-2 text-right font-medium">Última</th>
            <th className="py-2 text-right font-medium">Melhor</th>
            <th className="py-2 text-right font-medium">Ritmo</th>
            <th className="py-2 pr-4 text-right font-medium">Pits</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((d) => (
            <Row
              key={d.driverNumber}
              driver={d}
              info={drivers[d.driverNumber]}
              move={race.moves[d.driverNumber]}
              sessionBest={sessionBest}
              focused={focus === d.driverNumber}
              onSelect={toggleFocus}
            />
          ))}
        </tbody>
      </table>
    </div>
  );
}

const Row = memo(function Row({
  driver: d,
  info,
  move,
  sessionBest,
  focused,
  onSelect,
}: {
  driver: DriverState;
  info: DriverInfo | undefined;
  move: Move | undefined;
  sessionBest: number;
  focused: boolean;
  onSelect: (driverNumber: number) => void;
}) {
  const tyre = d.compound ? TYRES[d.compound] : undefined;
  const isLeader = d.position === 1;
  const lastIsBest = d.lastLap != null && d.lastLap === d.bestLap;
  const lastColor =
    lastIsBest && d.lastLap === sessionBest ? "text-session-best" : lastIsBest ? "text-personal-best" : "";

  return (
    <tr
      onClick={() => onSelect(d.driverNumber)}
      aria-selected={focused}
      className={`cursor-pointer border-b border-line/60 font-mono tabular-nums last:border-0 hover:bg-surface-2 ${
        focused ? "bg-surface-2 shadow-[inset_3px_0_0_var(--accent)]" : ""
      } ${d.retired ? "text-muted opacity-60" : ""}`}
    >
      <td className="py-2 pl-4">
        <span className="inline-flex w-8 items-center gap-1">
          <span className="w-4 text-right">{d.retired ? <abbr title="Abandonou" className="no-underline">AB</abbr> : (d.position ?? "—")}</span>
          {move && (
            <span
              key={move.at}
              className={`move-indicator text-[10px] ${move.direction > 0 ? "text-flag-green" : "text-flag-red"}`}
              aria-label={move.direction > 0 ? "ganhou posição" : "perdeu posição"}
            >
              {move.direction > 0 ? "▲" : "▼"}
            </span>
          )}
        </span>
      </td>
      <td className="py-2">
        <span className="flex items-center gap-2 font-sans">
          <span
            className="h-4 w-1 rounded-sm"
            style={{ background: info?.teamColour ? `#${info.teamColour}` : "var(--muted)" }}
            aria-hidden
          />
          <span className="w-6 text-right font-mono text-xs text-muted">{d.driverNumber}</span>
          <span className="font-semibold">{info?.acronym ?? "—"}</span>
          <span className="hidden text-xs text-muted 2xl:inline">{info?.teamName}</span>
        </span>
      </td>
      <td className="py-2 text-right">
        {d.retired ? <span className="font-sans text-xs">abandonou</span> : isLeader ? <span className="text-muted">Líder</span> : gap(d.gapToLeader, d.lapsDown)}
      </td>
      <td className="py-2 text-right">{isLeader || d.retired ? "" : gap(d.interval)}</td>
      <td className="py-2 pl-6">
        {tyre ? (
          <span className="inline-flex items-center gap-2" title={`${tyre.name}, ${d.tyreAge ?? "?"} voltas`}>
            <span
              className="flex size-5 items-center justify-center rounded-full border-2 text-[10px] font-bold"
              style={{ borderColor: tyre.color, color: tyre.color }}
            >
              {tyre.letter}
            </span>
            <span className="text-xs text-muted">{d.tyreAge ?? ""}</span>
            {d.pitWindow === 0 && !d.retired && (
              <span className="rounded bg-accent/15 px-1 text-[9px] font-semibold text-accent" title="Janela de pit aberta">
                PIT
              </span>
            )}
          </span>
        ) : (
          "—"
        )}
      </td>
      <td className={`py-2 text-right ${lastColor}`}>{lapTime(d.lastLap)}</td>
      <td className={`py-2 text-right ${d.bestLap === sessionBest ? "text-session-best" : "text-muted"}`}>
        {lapTime(d.bestLap)}
      </td>
      <td className="py-2 text-right text-muted">{lapTime(d.pace)}</td>
      <td className="py-2 pr-4 text-right">{d.pitStops ?? 0}</td>
    </tr>
  );
});
