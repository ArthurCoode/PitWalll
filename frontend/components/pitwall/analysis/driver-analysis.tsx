"use client";

import { useMemo, useState } from "react";

import type { DriverInfo, LapInfo, PitLossEstimate } from "@/lib/api";
import { projectRejoin } from "@/lib/strategy";
import { comparisonColors, teamColor, TYRES } from "@/lib/colors";
import { gap, lapTime } from "@/lib/format";
import { standings } from "@/lib/race/reducer";
import { useDriverLaps, useLapTelemetry } from "@/lib/race/session-data";
import type { DriverState } from "@/lib/race/types";
import { buildTrace, lapStats, miniSectors, sectorBoundaries } from "@/lib/telemetry";
import { LapChart } from "../lap-chart";
import { Panel, Select } from "../panel";
import { LapComparison } from "./lap-comparison";
import { MiniSectorMap } from "./minisector-map";
import { TelemetryTraces } from "./telemetry-traces";

/** Última volta "de corrida": a mais recente que não é saída dos boxes. */
function latestLap(laps: LapInfo[]): number | null {
  for (let i = laps.length - 1; i >= 0; i--) if (!laps[i].pitOutLap) return laps[i].lapNumber;
  return laps.at(-1)?.lapNumber ?? null;
}

function Stat({ label, value, hint }: { label: string; value: string; hint?: string }) {
  return (
    <div className="min-w-0 rounded-md border border-line bg-surface-2 px-3 py-2" title={hint}>
      <p className="truncate text-[10px] uppercase tracking-wider text-muted">{label}</p>
      <p className="mt-0.5 font-mono text-sm font-semibold tabular-nums">{value}</p>
    </div>
  );
}

/**
 * Painel de engenharia do piloto: leituras de estratégia, telemetria da volta comparada com outro
 * carro, minissetores e ritmo por stint. Sem escolha explícita, acompanha a última volta completada.
 */
export function DriverAnalysis({
  subject,
  drivers,
  catalog,
  sessionKey,
  virtualTime,
  explicit,
  onClose,
  pitLoss,
  neutralized,
}: {
  pitLoss: PitLossEstimate;
  /** Safety car, VSC ou bandeira vermelha: a parada custa menos e a projeção exagera a perda. */
  neutralized: boolean;
  subject: DriverState;
  drivers: Record<number, DriverState>;
  catalog: Record<number, DriverInfo>;
  sessionKey: number | undefined;
  virtualTime: string | undefined;
  /** O piloto foi escolhido pelo usuário (e não é o líder por padrão). */
  explicit: boolean;
  onClose: () => void;
}) {
  const info = catalog[subject.driverNumber];
  const order = standings(drivers);
  const defaultRival =
    order.find((d) => d.position === (subject.position ?? 1) - 1)?.driverNumber ??
    order.find((d) => d.driverNumber !== subject.driverNumber)?.driverNumber ??
    null;

  const [refChoice, setRefChoice] = useState<number | null>(null);
  const [rivalChoice, setRivalChoice] = useState<number | null>(null);
  const [rivalLapChoice, setRivalLapChoice] = useState<number | null>(null);
  const rival = rivalChoice ?? defaultRival;
  const rivalState = rival != null ? drivers[rival] : undefined;

  const refLaps = useDriverLaps(sessionKey, subject.driverNumber, subject.lap, virtualTime);
  const rivalLaps = useDriverLaps(sessionKey, rival, rivalState?.lap ?? null, virtualTime);
  const refLap = refChoice ?? latestLap(refLaps);
  const rivalLap =
    rivalLapChoice ??
    (refLap != null && rivalLaps.some((l) => l.lapNumber === refLap) ? refLap : latestLap(rivalLaps));

  const refTel = useLapTelemetry(sessionKey, subject.driverNumber, refLap, virtualTime);
  const rivalTel = useLapTelemetry(sessionKey, rival, rivalLap, virtualTime);

  const rivalInfo = rival != null ? catalog[rival] : undefined;
  const [refColor, rivalColor] = comparisonColors(teamColor(info), teamColor(rivalInfo));
  const refLabel = `${info?.acronym ?? subject.driverNumber} V${refLap ?? "?"}`;
  const rivalLabel = `${rivalInfo?.acronym ?? rival ?? "?"} V${rivalLap ?? "?"}`;

  const analysis = useMemo(() => {
    const refTrace = refTel.status === "ready" ? buildTrace(refTel.data) : null;
    const rivalTrace = rivalTel.status === "ready" ? buildTrace(rivalTel.data) : null;
    if (!refTrace || refTel.status !== "ready") return null;
    return {
      refTrace,
      refLapData: refTel.data,
      refStats: lapStats(refTrace),
      rivalTrace,
      rivalLapData: rivalTel.status === "ready" ? rivalTel.data : null,
      rivalStats: rivalTrace ? lapStats(rivalTrace) : null,
      winners: rivalTrace ? miniSectors(refTrace, rivalTrace, 24) : null,
      sectors: sectorBoundaries(refTrace, refTel.data),
    };
  }, [refTel, rivalTel]);

  const pitWindow = subject.pitWindow == null ? "—" : subject.pitWindow === 0 ? "aberta" : `em ${subject.pitWindow} v`;
  const paceDelta = subject.paceDelta == null ? "—" : `${subject.paceDelta > 0 ? "+" : ""}${subject.paceDelta.toFixed(3)} s`;
  const tyre = subject.compound ? TYRES[subject.compound] : undefined;
  const following = refChoice == null && rivalLapChoice == null;
  const rejoin = pitLoss.seconds != null ? projectRejoin(subject, order, pitLoss.seconds) : null;
  const name = (n: number) => catalog[n]?.acronym ?? `#${n}`;

  return (
    <Panel
      title="Análise do piloto"
      meta={explicit ? undefined : "o líder, por padrão · clique num piloto da classificação para trocar"}
      actions={
        explicit && (
          <button type="button" onClick={onClose} className="rounded-md px-2 py-1 text-xs text-muted transition-colors hover:bg-surface-2 hover:text-foreground">
            Voltar ao líder
          </button>
        )
      }
    >
      <div className="flex flex-wrap items-center gap-x-6 gap-y-3 border-b border-line px-4 py-3">
        <div className="flex items-center gap-3">
          <span className="h-10 w-1.5 rounded-sm" style={{ background: teamColor(info) }} aria-hidden />
          <div>
            <p className="text-lg font-semibold leading-tight">
              {info?.fullName ?? `Carro ${subject.driverNumber}`}
              <span className="ml-2 font-mono text-sm font-normal text-muted">#{subject.driverNumber}</span>
              {subject.retired && <span className="ml-2 rounded bg-flag-red/15 px-1.5 py-0.5 text-[10px] font-semibold uppercase text-flag-red">abandonou</span>}
            </p>
            <p className="text-xs text-muted">
              {info?.teamName ?? "—"} · P{subject.position ?? "—"} · volta {subject.lap ?? "—"}
              {tyre && ` · ${tyre.name.toLowerCase()} com ${subject.tyreAge ?? "?"} voltas`}
            </p>
          </div>
        </div>
        <div className="grid flex-1 grid-cols-2 gap-2 sm:grid-cols-3 lg:grid-cols-6">
          <Stat label="Ritmo" value={lapTime(subject.pace)} hint="Média das últimas 5 voltas válidas" />
          <Stat label="Δ ritmo p/ frente" value={paceDelta} hint="Ritmo menos o do carro da frente; negativo = mais rápido" />
          <Stat label="Alcança em" value={subject.lapsToCatch != null ? `${subject.lapsToCatch} v` : "—"} hint={`Intervalo atual ${gap(subject.interval)}`} />
          <Stat label="Degradação" value={subject.degradation != null ? `${subject.degradation.toFixed(3)} s/v` : "—"} hint="Perda por volta no stint, corrigida pelo combustível (Theil–Sen)" />
          <Stat label="Janela de pit" value={pitWindow} hint="Quando o desgaste acumulado supera o custo de uma parada" />
          <Stat label="Paradas" value={String(subject.pitStops ?? 0)} />
        </div>
      </div>

      <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1 border-b border-line bg-surface-2/60 px-4 py-2.5 text-sm" role="note">
        <span className="text-[10px] font-semibold uppercase tracking-wider text-muted">Se parar nesta volta</span>
        {subject.retired ? (
          <span className="text-muted">o piloto abandonou.</span>
        ) : pitLoss.seconds == null ? (
          <span className="text-muted">aguardando as primeiras paradas da corrida para estimar a perda no pit.</span>
        ) : !rejoin ? (
          <span className="text-muted">sem projeção para carros com volta a menos.</span>
        ) : (
          <>
            <span>
              volta em <strong className="font-mono">P{rejoin.position}</strong>
              {rejoin.lost > 0 ? ` (perde ${rejoin.lost} ${rejoin.lost === 1 ? "posição" : "posições"})` : " (sem perder posição)"}
              {rejoin.ahead && (
                <>
                  , <span className="font-mono">{rejoin.ahead.gap.toFixed(1)} s</span> atrás de {name(rejoin.ahead.driverNumber)}
                </>
              )}
              {rejoin.behind && (
                <>
                  {" "}e <span className="font-mono">{rejoin.behind.gap.toFixed(1)} s</span> à frente de {name(rejoin.behind.driverNumber)}
                </>
              )}
              .
            </span>
            <span className="text-xs text-muted">
              Perda estimada de {pitLoss.seconds.toFixed(1)} s (mediana de {pitLoss.stops} {pitLoss.stops === 1 ? "parada" : "paradas"} desta corrida).
              {neutralized && " Com a pista neutralizada, a parada custa menos do que isso."}
            </span>
          </>
        )}
      </div>

      <div className="flex flex-wrap items-center gap-x-5 gap-y-2 border-b border-line px-4 py-2.5">
        <Select label="Volta" value={refLap ?? ""} onChange={(v) => setRefChoice(Number(v))}>
          {refLaps.length === 0 && <option value="">—</option>}
          {[...refLaps].reverse().map((l) => (
            <option key={l.lapNumber} value={l.lapNumber}>
              V{l.lapNumber} · {lapTime(l.seconds)}
              {l.pitOutLap ? " · saída dos boxes" : ""}
            </option>
          ))}
        </Select>
        <Select
          label="Comparar com"
          value={rival ?? ""}
          onChange={(v) => {
            setRivalChoice(Number(v));
            setRivalLapChoice(null);
          }}
        >
          {order
            .filter((d) => d.driverNumber !== subject.driverNumber)
            .map((d) => (
              <option key={d.driverNumber} value={d.driverNumber}>
                P{d.position ?? "—"} {catalog[d.driverNumber]?.acronym ?? d.driverNumber}
              </option>
            ))}
        </Select>
        <Select label="na volta" value={rivalLap ?? ""} onChange={(v) => setRivalLapChoice(Number(v))}>
          {rivalLaps.length === 0 && <option value="">—</option>}
          {[...rivalLaps].reverse().map((l) => (
            <option key={l.lapNumber} value={l.lapNumber}>
              V{l.lapNumber} · {lapTime(l.seconds)}
              {l.pitOutLap ? " · saída dos boxes" : ""}
            </option>
          ))}
        </Select>
        <button
          type="button"
          disabled={following}
          onClick={() => {
            setRefChoice(null);
            setRivalLapChoice(null);
          }}
          className="ml-auto flex items-center gap-2 rounded-md border border-line-strong px-2.5 py-1 text-xs text-muted transition-colors enabled:hover:border-muted enabled:hover:text-foreground disabled:border-transparent"
        >
          <span className={`size-1.5 rounded-full ${following ? "bg-accent" : "bg-muted"}`} aria-hidden />
          {following ? "Acompanhando a última volta" : "Voltar a acompanhar"}
        </button>
      </div>

      <div className="grid gap-x-6 gap-y-5 p-4 xl:grid-cols-[minmax(0,1fr)_360px]">
        <div className="min-w-0">
          <h3 className="mb-2 text-[11px] font-medium uppercase tracking-wider text-muted">Telemetria da volta</h3>
          {analysis ? (
            <TelemetryTraces
              reference={{ trace: analysis.refTrace, color: refColor, label: refLabel }}
              comparison={analysis.rivalTrace ? { trace: analysis.rivalTrace, color: rivalColor, label: rivalLabel } : null}
              sectorMarks={analysis.sectors}
            />
          ) : (
            <Placeholder status={refLap == null ? "idle" : refTel.status} />
          )}
          <p className="mt-2 text-[11px] leading-relaxed text-muted">
            Dados públicos da OpenF1, a cerca de 4 amostras por segundo; o freio é só ligado ou desligado. Distância integrada da velocidade.
            Temperaturas, pressões, combustível e bateria são dados privados das equipes e não aparecem aqui.
          </p>
        </div>
        <div className="flex min-w-0 flex-col gap-5">
          <div>
            <h3 className="mb-2 text-[11px] font-medium uppercase tracking-wider text-muted">Minissetores</h3>
            {analysis?.winners && analysis.rivalTrace ? (
              <MiniSectorMap
                trace={analysis.refTrace}
                locations={analysis.refLapData.locations}
                winners={analysis.winners}
                colors={{ ref: refColor, cmp: rivalColor }}
                labels={{ ref: refLabel, cmp: rivalLabel }}
              />
            ) : (
              <Placeholder status={rivalLap == null ? "idle" : rivalTel.status} compact />
            )}
          </div>
          {analysis && (
            <LapComparison
              reference={{ label: refLabel, color: refColor, lap: analysis.refLapData, stats: analysis.refStats }}
              comparison={
                analysis.rivalLapData && analysis.rivalStats
                  ? { label: rivalLabel, color: rivalColor, lap: analysis.rivalLapData, stats: analysis.rivalStats }
                  : null
              }
            />
          )}
          <div>
            <h3 className="mb-2 text-[11px] font-medium uppercase tracking-wider text-muted">
              Tempos de volta por stint · {info?.acronym ?? subject.driverNumber}
            </h3>
            <LapChart laps={refLaps} />
          </div>
        </div>
      </div>

    </Panel>
  );
}

function Placeholder({ status, compact = false }: { status: "idle" | "loading" | "error" | "ready"; compact?: boolean }) {
  const text =
    status === "error"
      ? "Telemetria indisponível para esta volta."
      : status === "idle"
        ? "Nenhuma volta completada ainda."
        : "Carregando a telemetria…";
  return (
    <div className={`flex items-center justify-center rounded-md border border-dashed border-line text-sm text-muted ${compact ? "h-48" : "h-[560px]"}`}>
      {status === "loading" && <span className="mr-2 size-3 animate-spin rounded-full border-2 border-muted border-t-transparent motion-reduce:animate-none" aria-hidden />}
      {text}
    </div>
  );
}
