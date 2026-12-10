import Link from "next/link";

import { backendUrl, type RoomSummary, type SessionSummary } from "@/lib/api";
import { WatchButton } from "./watch-button";

async function load(): Promise<{ sessions: SessionSummary[]; rooms: RoomSummary[] } | null> {
  try {
    const [sessions, rooms] = await Promise.all([
      fetch(`${backendUrl()}/api/sessions`).then((r) => r.json()),
      fetch(`${backendUrl()}/api/rooms`).then((r) => r.json()),
    ]);
    return { sessions, rooms };
  } catch {
    return null;
  }
}

const dateFormat = new Intl.DateTimeFormat("pt-BR", { day: "2-digit", month: "short", year: "numeric" });

export async function SessionList() {
  const data = await load();
  if (!data) {
    return (
      <p className="mt-10 rounded-lg border border-line bg-surface p-6 text-muted">
        Não foi possível falar com o backend em <span className="font-mono text-foreground">{backendUrl()}</span>.
        Ele está rodando?
      </p>
    );
  }
  const label = (sessionKey: number) => {
    const s = data.sessions.find((x) => x.sessionKey === sessionKey);
    return s ? `${s.circuit} ${s.year}` : `Sessão ${sessionKey}`;
  };

  return (
    <>
      {data.rooms.length > 0 && (
        <section className="mt-10">
          <h2 className="text-sm font-medium uppercase tracking-wider text-muted">Salas abertas</h2>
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

      <section className="mt-10">
        <h2 className="text-sm font-medium uppercase tracking-wider text-muted">Sessões</h2>
        {data.sessions.length === 0 ? (
          <p className="mt-3 text-muted">Nenhuma sessão importada ainda. Importe uma pela API de admin.</p>
        ) : (
          <ul className="mt-3 grid gap-3 sm:grid-cols-2">
            {data.sessions.map((s) => (
              <li key={s.sessionKey} className="flex flex-col rounded-lg border border-line bg-surface p-5">
                <p className="font-mono text-xs uppercase tracking-wider text-muted">
                  {s.sessionType} · {dateFormat.format(new Date(s.dateStart))}
                </p>
                <p className="mt-1 text-xl font-semibold">
                  {s.circuit} <span className="font-normal text-muted">{s.year}</span>
                </p>
                <p className="mt-1 font-mono text-sm text-muted">
                  {s.totalLaps ? `${s.totalLaps} voltas` : "voltas ainda não importadas"}
                </p>
                <div className="mt-5">
                  {s.imported ? (
                    <WatchButton sessionKey={s.sessionKey} />
                  ) : (
                    <span className="text-sm text-muted">Importação em andamento</span>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>
    </>
  );
}

export function SessionListSkeleton() {
  return (
    <div className="mt-10 grid gap-3 sm:grid-cols-2" aria-busy="true" aria-label="Carregando sessões">
      {[0, 1].map((i) => (
        <div key={i} className="h-40 animate-pulse rounded-lg border border-line bg-surface" />
      ))}
    </div>
  );
}
