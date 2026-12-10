import Link from "next/link";

import { clock } from "@/lib/format";
import type { SessionSummary } from "@/lib/api";
import type { RaceState } from "@/lib/race/reducer";
import type { ConnectionState } from "@/lib/race/store";
import type { TrackStatus } from "@/lib/race/types";

const STATUS: Record<TrackStatus, { label: string; className: string }> = {
  GREEN: { label: "Pista livre", className: "bg-flag-green/15 text-flag-green" },
  SAFETY_CAR: { label: "Safety car", className: "bg-flag-yellow text-background" },
  SAFETY_CAR_ENDING: { label: "Safety car recolhendo", className: "bg-flag-yellow/20 text-flag-yellow" },
  VIRTUAL_SAFETY_CAR: { label: "Safety car virtual", className: "bg-flag-yellow text-background" },
  VIRTUAL_SAFETY_CAR_ENDING: { label: "VSC encerrando", className: "bg-flag-yellow/20 text-flag-yellow" },
  RED_FLAG: { label: "Bandeira vermelha", className: "bg-flag-red text-foreground" },
  CHEQUERED: { label: "Bandeira quadriculada", className: "bg-foreground text-background" },
};

const CONNECTION: Record<ConnectionState, { label: string; dot: string }> = {
  connecting: { label: "conectando", dot: "bg-muted" },
  open: { label: "ao vivo", dot: "bg-flag-green" },
  reconnecting: { label: "reconectando", dot: "bg-flag-yellow animate-pulse" },
  closed: { label: "desconectado", dot: "bg-flag-red" },
};

export function RaceHeader({
  race,
  session,
  connection,
}: {
  race: RaceState;
  session: SessionSummary | null;
  connection: ConnectionState;
}) {
  const status = race.trackStatus ? STATUS[race.trackStatus] : null;
  const weather = race.weather;
  const conn = CONNECTION[connection];
  return (
    <header className="border-b border-line bg-surface">
      <div className="mx-auto flex w-full max-w-6xl flex-wrap items-center gap-x-6 gap-y-2 px-4 py-3 sm:px-6">
        <Link href="/" className="font-mono text-xs uppercase tracking-[0.2em] text-accent">
          Pit Wall
        </Link>
        <h1 className="text-lg font-semibold">
          {session ? `${session.circuit} ${session.year}` : "Carregando…"}
          {session && <span className="ml-2 text-sm font-normal text-muted">{session.sessionType}</span>}
        </h1>
        {status && (
          <span className={`rounded px-2 py-0.5 text-xs font-semibold uppercase tracking-wide ${status.className}`}>
            {status.label}
          </span>
        )}
        <div className="ml-auto flex items-center gap-5 font-mono text-sm text-muted">
          {weather && (
            <span title="Ar / pista">
              {weather.airTemperature?.toFixed(0)}° / {weather.trackTemperature?.toFixed(0)}°
              {weather.rainfall ? <span className="ml-2 text-[var(--tyre-wet)]">chuva</span> : null}
            </span>
          )}
          <span title="Relógio da corrida (UTC)" className="text-foreground tabular-nums">
            {clock(race.replay?.virtualTime)}
          </span>
          <span className="flex items-center gap-2 text-xs">
            <span className={`size-2 rounded-full ${conn.dot}`} aria-hidden />
            {conn.label}
          </span>
        </div>
      </div>
    </header>
  );
}
