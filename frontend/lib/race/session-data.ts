"use client";

// Dados de apoio do painel buscados por REST. Tudo é cortado no servidor pelo tempo virtual da sala
// (?until=), para não entregar o resto da corrida antes da hora.

import { useEffect, useState } from "react";

import type { GapPoint, LapInfo, PitLossEstimate, SectorTimes, StintBar } from "@/lib/api";
import type { LapTelemetry } from "@/lib/telemetry";

/**
 * Voltas completadas de um piloto. Busca de novo quando a volta do piloto muda; `until` fica fora das
 * dependências de propósito, senão buscaria a cada atualização do relógio.
 */
export function useDriverLaps(
  sessionKey: number | undefined,
  driverNumber: number | null,
  lap: number | null,
  until: string | undefined,
): LapInfo[] {
  const [laps, setLaps] = useState<LapInfo[]>([]);
  useEffect(() => {
    if (sessionKey == null || driverNumber == null || !until) return;
    let cancelled = false;
    fetch(`/api/sessions/${sessionKey}/laps?driver=${driverNumber}&until=${encodeURIComponent(until)}`)
      .then((r) => (r.ok ? (r.json() as Promise<LapInfo[]>) : []))
      .then((data) => {
        if (!cancelled) setLaps(data);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sessionKey, driverNumber, lap]);
  return laps;
}

// A telemetria de uma volta completada não muda: fica em cache pela sessão da página.
const telemetryCache = new Map<string, LapTelemetry>();

export type Loadable<T> = { status: "idle" | "loading" | "error"; data: null } | { status: "ready"; data: T };

export function useLapTelemetry(
  sessionKey: number | undefined,
  driverNumber: number | null,
  lap: number | null,
  until: string | undefined,
): Loadable<LapTelemetry> {
  const key = sessionKey != null && driverNumber != null && lap != null ? `${sessionKey}:${driverNumber}:${lap}` : null;
  const cached = key ? telemetryCache.get(key) : undefined;
  const [state, setState] = useState<{ key: string | null; status: "loading" | "error" }>({ key: null, status: "loading" });
  useEffect(() => {
    if (!key || telemetryCache.has(key) || !until) return;
    let cancelled = false;
    fetch(`/api/sessions/${sessionKey}/telemetry?driver=${driverNumber}&lap=${lap}&until=${encodeURIComponent(until)}`)
      .then((r) => (r.ok ? (r.json() as Promise<LapTelemetry>) : Promise.reject(new Error(String(r.status)))))
      .then((data) => {
        telemetryCache.set(key, data);
        if (!cancelled) setState({ key, status: "loading" });
      })
      .catch(() => {
        if (!cancelled) setState({ key, status: "error" });
      });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);
  if (!key) return { status: "idle", data: null };
  if (cached) return { status: "ready", data: cached };
  return { status: state.key === key && state.status === "error" ? "error" : "loading", data: null };
}

/**
 * Busca `path?until=` de novo sempre que `key` muda (ex.: a volta do líder, inclusive num SEEK para
 * trás). Mantém o último valor enquanto a próxima busca não chega; respostas atrasadas são descartadas.
 */
function useRefreshing<T>(sessionKey: number | undefined, path: string, key: unknown, until: string | undefined, fallback: T): T {
  const [value, setValue] = useState<T>(fallback);
  useEffect(() => {
    if (sessionKey == null || !until) return;
    let cancelled = false;
    fetch(`/api/sessions/${sessionKey}/${path}?until=${encodeURIComponent(until)}`)
      .then((r) => (r.ok ? (r.json() as Promise<T>) : Promise.reject(new Error(String(r.status)))))
      .then((data) => {
        if (!cancelled) setValue(data);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
    // `until` fica fora: quem decide quando buscar é `key`.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sessionKey, path, key]);
  return value;
}

/** Stints de todos os pilotos. */
export function useStrategy(sessionKey: number | undefined, leaderLap: number | null, until: string | undefined): StintBar[] {
  return useRefreshing<StintBar[]>(sessionKey, "strategy", leaderLap, until, []);
}

/** Gap para o líder volta a volta. */
export function useGaps(sessionKey: number | undefined, leaderLap: number | null, until: string | undefined): GapPoint[] {
  return useRefreshing<GapPoint[]>(sessionKey, "gaps", leaderLap, until, []);
}

/** Perda estimada de uma parada; muda quando alguém completa uma volta de saída. */
export function usePitLoss(sessionKey: number | undefined, leaderLap: number | null, until: string | undefined): PitLossEstimate {
  return useRefreshing<PitLossEstimate>(sessionKey, "pit-loss", leaderLap, until, { seconds: null, stops: 0 });
}

/**
 * Setores da última volta de cada piloto. A chave é o total de voltas completadas por todos, para
 * atualizar a cada volta de cada piloto, e não só do líder.
 */
export function useSectors(sessionKey: number | undefined, lapsCompleted: number, until: string | undefined): SectorTimes[] {
  return useRefreshing<SectorTimes[]>(sessionKey, "sectors", lapsCompleted, until, []);
}

/** Largura do elemento em pixels, para desenhar os gráficos na resolução real (texto sem distorção). */
export function useElementWidth<T extends HTMLElement>(): [(el: T | null) => void, number] {
  const [el, setEl] = useState<T | null>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    if (!el) return;
    const observer = new ResizeObserver(([entry]) => setWidth(Math.floor(entry.contentRect.width)));
    observer.observe(el);
    return () => observer.disconnect();
  }, [el]);
  return [setEl, width];
}
