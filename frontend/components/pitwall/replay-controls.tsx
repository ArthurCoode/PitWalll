"use client";

import type { ClientCommand, ReplayStatus } from "@/lib/race/types";
import { SPEEDS } from "@/lib/race/types";

export function ReplayControls({
  replay,
  leaderLap,
  totalLaps,
  disabled,
  lastError,
  send,
}: {
  replay: ReplayStatus | null;
  leaderLap: number | null;
  totalLaps: number | null;
  disabled: boolean;
  lastError: string | null;
  send: (command: ClientCommand) => void;
}) {
  const playing = replay?.playing ?? false;
  const lap = leaderLap && totalLaps ? Math.min(leaderLap, totalLaps) : leaderLap;
  const progress = lap && totalLaps ? (lap / totalLaps) * 100 : 0;

  return (
    <footer className="sticky bottom-0 border-t border-line bg-surface/95 backdrop-blur">
      <div className="mx-auto flex w-full max-w-7xl flex-wrap items-center gap-4 px-4 py-3 sm:px-6">
        <button
          type="button"
          onClick={() => send({ cmd: playing ? "PAUSE" : "PLAY" })}
          disabled={disabled || !replay || replay.finished}
          className="flex size-10 items-center justify-center rounded-full bg-accent text-background transition-opacity hover:opacity-90 disabled:opacity-40"
          aria-label={playing ? "Pausar" : "Reproduzir"}
        >
          {playing ? (
            <svg viewBox="0 0 16 16" className="size-4" fill="currentColor" aria-hidden>
              <rect x="3" y="2" width="3.5" height="12" rx="1" />
              <rect x="9.5" y="2" width="3.5" height="12" rx="1" />
            </svg>
          ) : (
            <svg viewBox="0 0 16 16" className="ml-0.5 size-4" fill="currentColor" aria-hidden>
              <path d="M4 2.5v11a.5.5 0 0 0 .77.42l8.5-5.5a.5.5 0 0 0 0-.84l-8.5-5.5A.5.5 0 0 0 4 2.5Z" />
            </svg>
          )}
        </button>

        <div className="flex rounded-md border border-line p-0.5" role="group" aria-label="Velocidade">
          {SPEEDS.map((speed) => (
            <button
              key={speed}
              type="button"
              onClick={() => send({ cmd: "SPEED", value: speed })}
              disabled={disabled || !replay}
              aria-pressed={replay?.speed === speed}
              className={`rounded px-2.5 py-1 font-mono text-xs transition-colors disabled:opacity-40 ${
                replay?.speed === speed ? "bg-surface-2 text-foreground" : "text-muted hover:text-foreground"
              }`}
            >
              {speed}x
            </button>
          ))}
        </div>

        <div className="flex min-w-48 flex-1 items-center gap-3">
          <div className="h-1 flex-1 overflow-hidden rounded-full bg-line">
            <div className="h-full bg-accent transition-[width] duration-500" style={{ width: `${progress}%` }} />
          </div>
          <span className="font-mono text-sm tabular-nums">
            {replay?.finished ? "Fim do replay" : lap ? `Volta ${lap}${totalLaps ? ` / ${totalLaps}` : ""}` : "Pré-largada"}
          </span>
        </div>

        {lastError && <p className="w-full text-xs text-flag-red">{lastError}</p>}
      </div>
    </footer>
  );
}
