import { memo } from "react";

import { useRaceStore } from "@/lib/race/store";

import type { DriverInfo } from "@/lib/api";
import { gap, lapTime } from "@/lib/format";
import { standings, type Move, type RaceState } from "@/lib/race/reducer";
import type { DriverState } from "@/lib/race/types";

import { teamColor, TYRES } from "@/lib/colors";
import { Panel } from "./panel";

/** Abaixo de 1 s do carro da frente, o piloto pode usar o DRS (quando liberado pela direção). */
const DRS_RANGE = 1;

export function Leaderboard({ race, drivers }: { race: RaceState; drivers: Record<number, DriverInfo> }) {
  const rows = standings(race.drivers);
  const sessionBest = Math.min(...rows.map((d) => d.bestLap ?? Infinity));
  const focus = useRaceStore((s) => s.focus);
  const toggleFocus = useRaceStore((s) => s.toggleFocus);

  return (
    <Panel
      title="Classificação"
      actions={
        <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[11px] text-muted">
          <span className="flex items-center gap-1.5">
            <span className="size-2 rounded-full bg-session-best" aria-hidden /> melhor da corrida
          </span>
          <span className="flex items-center gap-1.5">
            <span className="size-2 rounded-full bg-personal-best" aria-hidden /> melhor pessoal
          </span>
          <span className="flex items-center gap-1.5">
            <span className="rounded bg-accent/15 px-1 font-mono text-[9px] font-semibold text-accent">DRS</span> a menos de 1 s
          </span>
        </span>
      }
    >
    <div className="overflow-x-auto">
      <table className="w-full min-w-[720px] border-collapse text-sm">
        <thead>
          <tr className="border-b border-line text-left text-[10px] uppercase tracking-wider text-muted">
            <th className="w-12 py-2 pl-4 font-medium">Pos</th>
            <th className="py-2 font-medium">Piloto</th>
            <th className="py-2 text-right font-medium">Líder</th>
            <th className="py-2 text-right font-medium">Intervalo</th>
            <th className="py-2 pl-6 font-medium">Pneu</th>
            <th className="py-2 text-right font-medium">Última</th>
            <th className="py-2 text-right font-medium">Melhor</th>
            <th className="py-2 text-right font-medium" title="Média das últimas 5 voltas válidas">Ritmo</th>
            <th className="py-2 text-right font-medium" title="Perda de tempo por volta no stint atual">Deg.</th>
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
    </Panel>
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
      className={`cursor-pointer border-b border-line/60 font-mono tabular-nums transition-colors last:border-0 hover:bg-surface-2 ${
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
          <span className="h-4 w-1 rounded-sm" style={{ background: teamColor(info) }} aria-hidden />
          <span className="w-6 text-right font-mono text-xs text-muted">{d.driverNumber}</span>
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              onSelect(d.driverNumber);
            }}
            aria-pressed={focused}
            className="rounded font-semibold hover:text-accent"
            aria-label={`Analisar ${info?.fullName ?? `o carro ${d.driverNumber}`}`}
          >
            {info?.acronym ?? "—"}
          </button>
          <span className="hidden truncate text-xs text-muted 2xl:inline">{info?.teamName}</span>
        </span>
      </td>
      <td className="py-2 text-right">
        {d.retired ? <span className="font-sans text-xs">abandonou</span> : isLeader ? <span className="text-muted">Líder</span> : gap(d.gapToLeader, d.lapsDown)}
      </td>
      <td className="py-2 text-right">
        {isLeader || d.retired ? (
          ""
        ) : d.interval != null && !d.lapsDown && d.interval < DRS_RANGE ? (
          <span className="inline-flex items-center gap-1.5" title="A menos de 1 s do carro da frente: zona de DRS">
            <span className="rounded bg-accent/15 px-1 text-[9px] font-semibold text-accent">DRS</span>
            {gap(d.interval)}
          </span>
        ) : (
          gap(d.interval)
        )}
      </td>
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
      <td className="py-2 text-right text-muted">{d.degradation != null ? d.degradation.toFixed(2) : "—"}</td>
      <td className="py-2 pr-4 text-right">{d.pitStops ?? 0}</td>
    </tr>
  );
});
