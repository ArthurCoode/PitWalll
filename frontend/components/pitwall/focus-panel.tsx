"use client";

import { useEffect, useState } from "react";

import type { DriverInfo } from "@/lib/api";
import { gap, lapTime } from "@/lib/format";
import type { DriverState } from "@/lib/race/types";
import { LapChart, type ChartLap } from "./lap-chart";

/**
 * Voltas do piloto até o tempo virtual atual. Busca de novo a cada volta completada, e o corte é
 * feito no servidor (?until=), para não entregar o resto da corrida antes da hora.
 */
function useLaps(sessionKey: number | undefined, driverNumber: number, lap: number | null, until: string | undefined) {
  const [laps, setLaps] = useState<ChartLap[]>([]);
  useEffect(() => {
    if (sessionKey == null || !until) return;
    let cancelled = false;
    fetch(`/api/sessions/${sessionKey}/laps?driver=${driverNumber}&until=${encodeURIComponent(until)}`)
      .then((r) => (r.ok ? (r.json() as Promise<ChartLap[]>) : []))
      .then((data) => {
        if (!cancelled) setLaps(data);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
    // `until` fica de fora de propósito: só buscamos de novo quando a volta muda.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sessionKey, driverNumber, lap]);
  return laps;
}

function Stat({ label, value, hint }: { label: string; value: string; hint?: string }) {
  return (
    <div className="rounded-md bg-surface-2 px-3 py-2" title={hint}>
      <p className="text-[10px] uppercase tracking-wider text-muted">{label}</p>
      <p className="mt-0.5 font-mono text-sm font-semibold tabular-nums">{value}</p>
    </div>
  );
}

export function FocusPanel({
  driver,
  info,
  sessionKey,
  virtualTime,
  onClose,
}: {
  driver: DriverState;
  info: DriverInfo | undefined;
  sessionKey: number | undefined;
  virtualTime: string | undefined;
  onClose: () => void;
}) {
  const laps = useLaps(sessionKey, driver.driverNumber, driver.lap, virtualTime);
  const window =
    driver.pitWindow == null ? "—" : driver.pitWindow === 0 ? "aberta" : `em ${driver.pitWindow} v`;
  const delta =
    driver.paceDelta == null ? "—" : `${driver.paceDelta > 0 ? "+" : ""}${driver.paceDelta.toFixed(3)} s`;

  return (
    <section className="rounded-lg border border-line bg-surface p-4" aria-label={`Piloto em foco: ${info?.fullName ?? driver.driverNumber}`}>
      <header className="flex items-center gap-3">
        <span className="h-8 w-1 rounded-sm" style={{ background: info?.teamColour ? `#${info.teamColour}` : "var(--muted)" }} />
        <div>
          <p className="font-semibold">
            {info?.fullName ?? `Carro ${driver.driverNumber}`}
            {driver.retired && <span className="ml-2 text-xs font-normal text-flag-red">abandonou</span>}
          </p>
          <p className="text-xs text-muted">
            {info?.teamName} · P{driver.position ?? "—"} · volta {driver.lap ?? "—"}
          </p>
        </div>
        <button type="button" onClick={onClose} className="ml-auto text-xs text-muted hover:text-foreground" aria-label="Tirar o foco">
          fechar
        </button>
      </header>
      <div className="mt-3 grid grid-cols-3 gap-2">
        <Stat label="Ritmo" value={lapTime(driver.pace)} hint="Média das últimas 5 voltas válidas" />
        <Stat label="Δ p/ frente" value={delta} hint="Ritmo menos o do carro da frente; negativo = mais rápido" />
        <Stat label="Alcança em" value={driver.lapsToCatch != null ? `${driver.lapsToCatch} v` : "—"} hint={`Intervalo atual ${gap(driver.interval)}`} />
        <Stat label="Degradação" value={driver.degradation != null ? `${driver.degradation.toFixed(3)} s/v` : "—"} hint="Theil–Sen, corrigido pelo combustível" />
        <Stat label="Janela de pit" value={window} hint="Quando o desgaste acumulado supera o custo de uma parada" />
        <Stat label="Pneu" value={driver.compound ? `${driver.compound.slice(0, 1)} · ${driver.tyreAge ?? "?"} v` : "—"} />
      </div>
      <h3 className="mt-4 text-[11px] font-medium uppercase tracking-wider text-muted">Tempos de volta por stint</h3>
      <div className="mt-2">
        <LapChart laps={laps} />
      </div>
    </section>
  );
}
