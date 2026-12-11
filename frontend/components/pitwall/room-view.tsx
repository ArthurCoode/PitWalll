"use client";

import Link from "next/link";
import { use, useCallback, useEffect, useState } from "react";

import type { DriverInfo, SessionSummary, Track } from "@/lib/api";
import { PositionBuffer, type PositionsSample } from "@/lib/race/positions";
import { standings } from "@/lib/race/reducer";
import { useGaps, usePitLoss, useSectors, useStrategy } from "@/lib/race/session-data";
import { useRaceStore } from "@/lib/race/store";
import { useRaceSocket } from "@/lib/race/use-race-socket";
import { Leaderboard } from "./leaderboard";
import { RaceHeader } from "./race-header";
import { ReplayControls } from "./replay-controls";
import { DriverAnalysis } from "./analysis/driver-analysis";
import { GapChart } from "./gap-chart";
import { RaceFeed } from "./race-feed";
import { StrategyChart } from "./strategy-chart";
import { TrackMap } from "./track-map";

interface Catalog {
  session: SessionSummary | null;
  drivers: Record<number, DriverInfo>;
  track: Track | null;
}

/** Nomes, cores das equipes e dados da sessão: carregados uma vez, quando o status diz qual é a sessão. */
function useCatalog(sessionKey: number | undefined): Catalog {
  const [catalog, setCatalog] = useState<Catalog>({ session: null, drivers: {}, track: null });
  useEffect(() => {
    if (sessionKey == null) return;
    let cancelled = false;
    Promise.all([
      fetch("/api/sessions").then((r) => r.json() as Promise<SessionSummary[]>),
      fetch(`/api/sessions/${sessionKey}/drivers`).then((r) => r.json() as Promise<DriverInfo[]>),
      fetch(`/api/sessions/${sessionKey}/track`).then((r) => (r.ok ? (r.json() as Promise<Track>) : null)),
    ])
      .then(([sessions, drivers, track]) => {
        if (cancelled) return;
        setCatalog({
          session: sessions.find((s) => s.sessionKey === sessionKey) ?? null,
          drivers: Object.fromEntries(drivers.map((d) => [d.driverNumber, d])),
          track,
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
  // Um buffer por sala; as amostras não passam pelo estado do React.
  const [buffer] = useState(() => new PositionBuffer());
  useEffect(() => () => buffer.clear(), [buffer, roomId]);
  const onPositions = useCallback((samples: PositionsSample[]) => buffer.add(samples), [buffer]);
  // SEEK: as posições antigas não valem mais; o mapa espera as amostras da época nova.
  const onEpochChange = useCallback(() => buffer.clear(), [buffer]);
  const send = useRaceSocket(roomId, onPositions, onEpochChange);
  const race = useRaceStore((s) => s.race);
  const connection = useRaceStore((s) => s.connection);
  const closedReason = useRaceStore((s) => s.closedReason);
  const catalog = useCatalog(race.replay?.sessionKey);
  const focus = useRaceStore((s) => s.focus);
  const toggleFocus = useRaceStore((s) => s.toggleFocus);
  const order = standings(race.drivers).map((d) => d.driverNumber);
  // Sem piloto escolhido, a análise mostra o líder.
  const subjectNumber = focus != null && race.drivers[focus] ? focus : order[0];
  const subject = subjectNumber != null ? race.drivers[subjectNumber] : undefined;
  const lap = leaderLap(race.drivers);
  const sessionKey = race.replay?.sessionKey;
  const virtualTime = race.replay?.virtualTime;
  const stints = useStrategy(sessionKey, lap, virtualTime);
  const gaps = useGaps(sessionKey, lap, virtualTime);
  const pitLoss = usePitLoss(sessionKey, lap, virtualTime);
  const lapsCompleted = Object.values(race.drivers).reduce((sum, d) => sum + (d.lap ?? 0), 0);
  const sectorList = useSectors(sessionKey, lapsCompleted, virtualTime);
  const sectors = Object.fromEntries(sectorList.map((s) => [s.driverNumber, s]));
  const retired = Object.values(race.drivers)
    .filter((d) => d.retired)
    .map((d) => d.driverNumber);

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
      <RaceHeader race={race} session={catalog.session} connection={connection} leaderLap={lap} />
      <main className="mx-auto flex w-full max-w-[1680px] flex-1 flex-col gap-4 px-4 py-4 sm:px-6">
        {!race.ready ? (
          <div className="flex flex-1 flex-col items-center justify-center gap-3 py-24 text-muted">
            <span className="size-5 animate-spin rounded-full border-2 border-muted border-t-transparent motion-reduce:animate-none" aria-hidden />
            Conectando à sala…
          </div>
        ) : (
          <>
            <div className="grid items-start gap-4 xl:grid-cols-[minmax(0,1.7fr)_minmax(0,1fr)]">
              <Leaderboard race={race} drivers={catalog.drivers} sectors={sectors} pitLoss={pitLoss.seconds} />
              <div className="flex min-w-0 flex-col gap-4">
                <TrackMap track={catalog.track} drivers={Object.values(catalog.drivers)} buffer={buffer} retired={retired} />
                <RaceFeed feed={race.feed} drivers={catalog.drivers} />
              </div>
            </div>
            {subject && (
              <DriverAnalysis
                key={subject.driverNumber}
                subject={subject}
                drivers={race.drivers}
                catalog={catalog.drivers}
                sessionKey={sessionKey}
                virtualTime={virtualTime}
                explicit={focus != null}
                pitLoss={pitLoss}
                neutralized={race.trackStatus != null && race.trackStatus !== "GREEN" && race.trackStatus !== "CHEQUERED"}
                onClose={() => focus != null && toggleFocus(focus)}
              />
            )}
            <GapChart gaps={gaps} stints={stints} order={order} catalog={catalog.drivers} focus={focus} onSelect={toggleFocus} />
            <StrategyChart
              stints={stints}
              order={order}
              catalog={catalog.drivers}
              totalLaps={catalog.session?.totalLaps ?? null}
              leaderLap={lap}
              focus={focus}
              onSelect={toggleFocus}
            />
          </>
        )}
      </main>
      <ReplayControls
        replay={race.replay}
        leaderLap={lap}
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
