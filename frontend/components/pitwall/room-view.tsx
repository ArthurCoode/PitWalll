"use client";

import Link from "next/link";
import { use, useEffect, useState } from "react";

import type { DriverInfo, SessionSummary } from "@/lib/api";
import { useRaceStore } from "@/lib/race/store";
import { useRaceSocket } from "@/lib/race/use-race-socket";
import { Leaderboard } from "./leaderboard";
import { RaceHeader } from "./race-header";
import { ReplayControls } from "./replay-controls";

interface Catalog {
  session: SessionSummary | null;
  drivers: Record<number, DriverInfo>;
}

/** Nomes, cores das equipes e dados da sessão: carregados uma vez, quando o status diz qual é a sessão. */
function useCatalog(sessionKey: number | undefined): Catalog {
  const [catalog, setCatalog] = useState<Catalog>({ session: null, drivers: {} });
  useEffect(() => {
    if (sessionKey == null) return;
    let cancelled = false;
    Promise.all([
      fetch("/api/sessions").then((r) => r.json() as Promise<SessionSummary[]>),
      fetch(`/api/sessions/${sessionKey}/drivers`).then((r) => r.json() as Promise<DriverInfo[]>),
    ])
      .then(([sessions, drivers]) => {
        if (cancelled) return;
        setCatalog({
          session: sessions.find((s) => s.sessionKey === sessionKey) ?? null,
          drivers: Object.fromEntries(drivers.map((d) => [d.driverNumber, d])),
        });
      })
      .catch(() => {
        // sem nomes, a tabela mostra só os números
      });
    return () => {
      cancelled = true;
    };
  }, [sessionKey]);
  return catalog;
}

export function RoomView({ params }: { params: Promise<{ roomId: string }> }) {
  const { roomId } = use(params);
  const send = useRaceSocket(roomId);
  const race = useRaceStore((s) => s.race);
  const connection = useRaceStore((s) => s.connection);
  const closedReason = useRaceStore((s) => s.closedReason);
  const catalog = useCatalog(race.replay?.sessionKey);

  if (connection === "closed") {
    return (
      <main className="flex flex-1 flex-col items-center justify-center gap-4 p-8 text-center">
        <p className="text-lg">{closedReason}</p>
        <Link href="/" className="text-accent hover:underline">
          Voltar para a lista de corridas
        </Link>
      </main>
    );
  }

  return (
    <div className="flex min-h-screen flex-1 flex-col">
      <RaceHeader race={race} session={catalog.session} connection={connection} />
      <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-4 sm:px-6">
        {race.ready ? (
          <Leaderboard race={race} drivers={catalog.drivers} />
        ) : (
          <p className="py-20 text-center text-muted">Conectando à sala…</p>
        )}
      </main>
      <ReplayControls
        replay={race.replay}
        leaderLap={leaderLap(race.drivers)}
        totalLaps={catalog.session?.totalLaps ?? null}
        disabled={connection !== "open"}
        lastError={race.lastError}
        send={send}
      />
    </div>
  );
}

function leaderLap(drivers: Record<number, { position: number | null; lap: number | null }>): number | null {
  const leader = Object.values(drivers).find((d) => d.position === 1);
  return leader?.lap ?? null;
}
