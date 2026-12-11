import Link from "next/link";
import { cache } from "react";

import { backendUrl, sessionTypeName, type RoomSummary, type SessionSummary } from "@/lib/api";
import { WatchButton } from "./watch-button";

/** Uma busca por requisição, compartilhada entre os números do topo e a lista de corridas. */
const loadCatalog = cache(async (): Promise<{ sessions: SessionSummary[]; rooms: RoomSummary[] } | null> => {
  try {
    const [sessions, rooms] = await Promise.all([
      fetch(`${backendUrl()}/api/sessions`).then((r) => r.json() as Promise<SessionSummary[]>),
      fetch(`${backendUrl()}/api/rooms`).then((r) => r.json() as Promise<RoomSummary[]>),
    ]);
    return { sessions, rooms };
  } catch {
    return null;
  }
});

const dateFormat = new Intl.DateTimeFormat("pt-BR", { day: "2-digit", month: "short" });

/** Corridas por temporada, da mais recente para a mais antiga. */
function bySeason(sessions: SessionSummary[]): [number, SessionSummary[]][] {
  const seasons = new Map<number, SessionSummary[]>();
  for (const s of [...sessions].sort((a, b) => b.dateStart.localeCompare(a.dateStart))) {
    seasons.set(s.year, [...(seasons.get(s.year) ?? []), s]);
  }
  return [...seasons.entries()].sort(([a], [b]) => b - a);
}

export async function CatalogStats() {
  const data = await loadCatalog();
  const ready = data?.sessions.filter((s) => s.imported) ?? [];
  const years = ready.map((s) => s.year);
  const [first, last] = [Math.min(...years), Math.max(...years)];
  const stats = [
    { value: ready.length > 0 ? String(ready.length) : "–", label: "corridas para assistir" },
    {
      value: years.length === 0 ? "–" : first === last ? String(first) : `${first}–${last}`,
      label: first === last ? "temporada" : "temporadas",
    },
    { value: "3,7 Hz", label: "telemetria por carro" },
    { value: "250 ms", label: "atualização do mapa" },
  ];
  return (
    <dl className="grid grid-cols-2 gap-px overflow-hidden rounded-xl border border-line bg-line md:grid-cols-4">
      {stats.map((s) => (
        <div key={s.label} className="bg-surface px-5 py-4">
          <dt className="text-sm text-muted">{s.label}</dt>
          <dd className="mt-1 font-mono text-2xl font-semibold tabular-nums">{s.value}</dd>
        </div>
      ))}
    </dl>
  );
}

export async function SessionList() {
  const data = await loadCatalog();
  if (!data) {
    return (
      <p className="mt-8 rounded-lg border border-line bg-surface p-6 text-muted">
        Não foi possível falar com o backend em <span className="font-mono text-foreground">{backendUrl()}</span>.
        Ele está rodando?
      </p>
    );
  }
  const label = (sessionKey: number) => {
    const s = data.sessions.find((x) => x.sessionKey === sessionKey);
    return s ? `${s.circuit} ${s.year}` : `Sessão ${sessionKey}`;
  };
  const seasons = bySeason(data.sessions);

  return (
    <>
      {data.rooms.length > 0 && (
        <section className="mt-8">
          <h3 className="text-sm font-medium uppercase tracking-wider text-muted">Salas abertas</h3>
          <ul className="mt-3 divide-y divide-line rounded-lg border border-line bg-surface">
            {data.rooms.map((room) => (
              <li key={room.id} className="flex items-center justify-between gap-4 px-5 py-3">
                <span>
                  {label(room.sessionKey)}
                  <span className="ml-3 font-mono text-xs text-muted">
                    {room.finished ? "encerrado" : room.playing ? `tocando ${room.speed}x` : "pausado"}
                  </span>
                </span>
                <Link href={`/salas/${room.id}`} className="text-sm text-accent hover:underline">
                  Entrar
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}

      {seasons.length === 0 ? (
        <p className="mt-8 text-muted">Nenhuma sessão importada ainda. Importe uma pela API de admin.</p>
      ) : (
        <>
          {seasons.length > 1 && (
            <nav aria-label="Temporadas" className="mt-8 flex flex-wrap gap-2">
              {seasons.map(([year, list]) => (
                <a
                  key={year}
                  href={`#temporada-${year}`}
                  className="rounded-full border border-line px-3 py-1 font-mono text-sm transition-colors hover:border-line-strong hover:bg-surface-2"
                >
                  {year} <span className="text-muted">· {list.length}</span>
                </a>
              ))}
            </nav>
          )}
          {seasons.map(([year, list]) => (
            <section key={year} id={`temporada-${year}`} className="mt-10 scroll-mt-8">
              <h3 className="font-mono text-sm uppercase tracking-wider text-muted">Temporada {year}</h3>
              <ul className="mt-3 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                {list.map((s) => (
                  <li key={s.sessionKey} className="flex flex-col rounded-lg border border-line bg-surface p-5">
                    <p className="font-mono text-xs uppercase tracking-wider text-muted">
                      {sessionTypeName(s.sessionType)} · {dateFormat.format(new Date(s.dateStart))}
                    </p>
                    <p className="mt-1 text-lg font-semibold">{s.circuit}</p>
                    <p className="mt-1 font-mono text-sm text-muted">
                      {s.totalLaps ? `${s.totalLaps} voltas` : "voltas ainda não importadas"}
                    </p>
                    <div className="mt-4">
                      {s.imported ? (
                        <WatchButton sessionKey={s.sessionKey} />
                      ) : (
                        <span className="text-sm text-muted">Importação em andamento</span>
                      )}
                    </div>
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </>
      )}
    </>
  );
}

export function SessionListSkeleton() {
  return (
    <div className="mt-8 grid gap-3 sm:grid-cols-2 lg:grid-cols-3" aria-busy="true" aria-label="Carregando sessões">
      {[0, 1, 2].map((i) => (
        <div key={i} className="h-40 animate-pulse rounded-lg border border-line bg-surface" />
      ))}
    </div>
  );
}
