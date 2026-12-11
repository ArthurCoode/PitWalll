import Link from "next/link";
import type { ReactNode } from "react";

import { clock } from "@/lib/format";
import { sessionTypeName, type SessionSummary } from "@/lib/api";
import type { RaceState } from "@/lib/race/reducer";
import type { ConnectionState } from "@/lib/race/store";
import type { TrackStatus } from "@/lib/race/types";

const STATUS: Record<TrackStatus, { label: string; className: string }> = {
  GREEN: { label: "Pista livre", className: "border-flag-green/40 bg-flag-green/10 text-flag-green" },
  SAFETY_CAR: { label: "Safety car", className: "border-flag-yellow bg-flag-yellow text-background" },
  SAFETY_CAR_ENDING: { label: "Safety car recolhendo", className: "border-flag-yellow/50 bg-flag-yellow/15 text-flag-yellow" },
  VIRTUAL_SAFETY_CAR: { label: "Safety car virtual", className: "border-flag-yellow bg-flag-yellow text-background" },
  VIRTUAL_SAFETY_CAR_ENDING: { label: "VSC encerrando", className: "border-flag-yellow/50 bg-flag-yellow/15 text-flag-yellow" },
  RED_FLAG: { label: "Bandeira vermelha", className: "border-flag-red bg-flag-red text-foreground" },
  CHEQUERED: { label: "Bandeira quadriculada", className: "border-foreground bg-foreground text-background" },
};

// "Sincronizado" e não "ao vivo": é um replay; o indicador diz só que o painel está recebendo a sala.
const CONNECTION: Record<ConnectionState, { label: string; dot: string }> = {
  connecting: { label: "conectando", dot: "bg-muted" },
  open: { label: "sincronizado", dot: "bg-flag-green" },
  reconnecting: { label: "reconectando", dot: "bg-flag-yellow animate-pulse motion-reduce:animate-none" },
  closed: { label: "desconectado", dot: "bg-flag-red" },
};

function Reading({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex flex-col">
      <span className="text-[10px] uppercase tracking-wider text-muted">{label}</span>
      <span className="font-mono text-sm tabular-nums text-foreground">{children}</span>
    </div>
  );
}

export function RaceHeader({
  race,
  session,
  connection,
  leaderLap,
}: {
  race: RaceState;
  session: SessionSummary | null;
  connection: ConnectionState;
  leaderLap: number | null;
}) {
  const status = race.trackStatus ? STATUS[race.trackStatus] : null;
  const weather = race.weather;
  const conn = CONNECTION[connection];
  const total = session?.totalLaps ?? null;
  const lap = leaderLap != null && total != null ? Math.min(leaderLap, total) : leaderLap;
  const date = session ? new Date(session.dateStart).toLocaleDateString("pt-BR", { day: "2-digit", month: "short", year: "numeric" }) : null;

  return (
    <header className="border-b border-line bg-surface">
      <div className="mx-auto flex w-full max-w-[1680px] flex-wrap items-center gap-x-8 gap-y-3 px-4 py-3 sm:px-6">
        <div className="flex items-center gap-4">
          <Link href="/" className="font-mono text-xs uppercase tracking-[0.2em] text-accent transition-opacity hover:opacity-80">
            Pit Wall
          </Link>
          <span className="h-8 w-px bg-line" aria-hidden />
          <div>
            <h1 className="text-lg font-semibold leading-tight">{session ? `${session.circuit} ${session.year}` : "Carregando…"}</h1>
            {session && (
              <p className="text-xs text-muted">
                {sessionTypeName(session.sessionType)} · {date} · replay
              </p>
            )}
          </div>
        </div>

        <div className="flex items-baseline gap-2 font-mono tabular-nums" aria-label={lap ? `Volta ${lap} de ${total ?? "?"}` : "Antes da largada"}>
          <span className="text-[10px] uppercase tracking-wider text-muted">Volta</span>
          <span className="text-2xl font-semibold">{lap ?? "—"}</span>
          {total != null && <span className="text-sm text-muted">/ {total}</span>}
        </div>

        {status && (
          <span className={`rounded border px-2.5 py-1 text-xs font-semibold uppercase tracking-wide transition-colors ${status.className}`} role="status">
            {status.label}
          </span>
        )}

        <div className="ml-auto flex flex-wrap items-center gap-x-6 gap-y-2">
          {weather && (
            <>
              <Reading label="Ar">{weather.airTemperature != null ? `${weather.airTemperature.toFixed(1)}°` : "—"}</Reading>
              <Reading label="Pista">{weather.trackTemperature != null ? `${weather.trackTemperature.toFixed(1)}°` : "—"}</Reading>
              <Reading label="Umidade">{weather.humidity != null ? `${weather.humidity.toFixed(0)}%` : "—"}</Reading>
              <Reading label="Vento">{weather.windSpeed != null ? `${weather.windSpeed.toFixed(1)} m/s` : "—"}</Reading>
              <Reading label="Chuva">{weather.rainfall ? <span className="text-[var(--tyre-wet)]">sim</span> : "não"}</Reading>
            </>
          )}
          <span className="hidden h-8 w-px bg-line sm:block" aria-hidden />
          <Reading label="Relógio (UTC)">{clock(race.replay?.virtualTime)}</Reading>
          <span className="flex items-center gap-2 text-xs text-muted" role="status">
            <span className={`size-2 rounded-full ${conn.dot}`} aria-hidden />
            {conn.label}
          </span>
        </div>
      </div>
    </header>
  );
}
