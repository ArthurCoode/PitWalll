"use client";

import { useCallback, useEffect, useRef } from "react";

import { useRaceStore } from "./store";
import type { PositionsSample } from "./positions";
import type { ClientCommand, ServerMessage } from "./types";

/** Códigos de fechamento definidos pelo backend: não adianta reconectar. */
const FINAL_CLOSE_CODES: Record<number, string> = {
  4404: "Sala não encontrada. Ela pode ter sido encerrada.",
  4410: "A sala foi encerrada.",
};

function socketUrl(roomId: string): string {
  const base =
    process.env.NEXT_PUBLIC_WS_URL ??
    `${window.location.protocol === "https:" ? "wss" : "ws"}://${window.location.hostname}:8090`;
  return `${base}/ws/rooms/${roomId}`;
}

/**
 * Conecta ao WebSocket da sala e aplica cada mensagem no store.
 *
 * - O servidor manda o SNAPSHOT primeiro; depois, deltas com seq.
 * - Se o redutor detecta um buraco no seq, pedimos {"cmd": "RESYNC"}.
 * - Queda de conexão: reconecta com backoff exponencial (0,5 s até 10 s). A nova conexão
 *   recebe um snapshot novo, então nada se perde.
 */
export function useRaceSocket(
  roomId: string,
  onPositions?: (samples: PositionsSample[]) => void,
  onEpochChange?: () => void,
) {
  const socket = useRef<WebSocket | null>(null);
  const positionsHandler = useRef(onPositions);
  const epochHandler = useRef(onEpochChange);
  useEffect(() => {
    positionsHandler.current = onPositions;
    epochHandler.current = onEpochChange;
  }, [onPositions, onEpochChange]);

  useEffect(() => {
    const { receive, setConnection, reset } = useRaceStore.getState();
    reset();
    let attempt = 0;
    let retry: ReturnType<typeof setTimeout> | undefined;
    let disposed = false;
    // Época das amostras no buffer do mapa. Num SEEK, as posições antigas não valem mais.
    let epoch = -1;

    const connect = () => {
      const ws = new WebSocket(socketUrl(roomId));
      socket.current = ws;
      ws.onopen = () => {
        attempt = 0;
        setConnection("open");
      };
      ws.onmessage = (event) => {
        const message = JSON.parse(event.data) as ServerMessage;
        if (receive(message)) {
          ws.send(JSON.stringify({ cmd: "RESYNC" } satisfies ClientCommand));
        }
        if (message.kind === "SNAPSHOT" && message.epoch > epoch) {
          if (epoch >= 0) epochHandler.current?.();
          epoch = message.epoch;
        }
        // As amostras do mapa vão direto para o buffer, fora do React. Repetidas são ignoradas lá.
        if (message.kind === "POSITIONS" && message.epoch >= epoch) {
          positionsHandler.current?.(message.samples as PositionsSample[]);
        }
      };
      ws.onclose = (event) => {
        if (disposed) return;
        const final = FINAL_CLOSE_CODES[event.code];
        if (final) {
          setConnection("closed", final);
          return;
        }
        setConnection("reconnecting");
        retry = setTimeout(connect, Math.min(10_000, 500 * 2 ** attempt++));
      };
    };

    connect();
    return () => {
      disposed = true;
      clearTimeout(retry);
      socket.current?.close();
      socket.current = null;
    };
  }, [roomId]);

  return useCallback((command: ClientCommand) => {
    const ws = socket.current;
    if (ws?.readyState === WebSocket.OPEN) {
      ws.send(JSON.stringify(command));
    }
  }, []);
}
