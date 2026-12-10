"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";

import { problemMessage, type RoomSummary } from "@/lib/api";

/** Cria uma sala, já tocando a 5x (a largada fica a ~1 min), e abre o painel. */
export function WatchButton({ sessionKey }: { sessionKey: number }) {
  const router = useRouter();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function watch() {
    setPending(true);
    setError(null);
    try {
      const created = await fetch("/api/rooms", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ sessionKey, speed: 5 }),
      });
      if (!created.ok) {
        setError(await problemMessage(created));
        return;
      }
      const room = (await created.json()) as RoomSummary;
      await fetch(`/api/rooms/${room.id}/commands`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ cmd: "PLAY" }),
      });
      router.push(`/salas/${room.id}`);
    } catch {
      setError("Backend indisponível.");
    } finally {
      setPending(false);
    }
  }

  return (
    <div>
      <button
        type="button"
        onClick={watch}
        disabled={pending}
        className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-background transition-opacity hover:opacity-90 disabled:opacity-50"
      >
        {pending ? "Abrindo sala…" : "Assistir replay"}
      </button>
      {error && <p className="mt-2 text-sm text-flag-red">{error}</p>}
    </div>
  );
}
