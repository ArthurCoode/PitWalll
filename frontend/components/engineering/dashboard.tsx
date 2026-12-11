"use client";

import { useEffect, useRef, useState } from "react";

import {
  compact,
  duration,
  pushSample,
  recentAverage,
  toSample,
  type EngineeringSample,
  type EngineeringSummary,
} from "@/lib/engineering";
import { Sparkline } from "./sparkline";

const POLL_MS = 1000;

/** Lê o resumo a cada segundo e guarda o último minuto de amostras. */
function useEngineering() {
  const [summary, setSummary] = useState<EngineeringSummary | null>(null);
  const [history, setHistory] = useState<EngineeringSample[]>([]);
  const [online, setOnline] = useState(true);
  const previous = useRef<EngineeringSummary | null>(null);

  useEffect(() => {
    let cancelled = false;
    const poll = async () => {
      try {
        const response = await fetch("/api/engineering", { cache: "no-store" });
        if (!response.ok) throw new Error(String(response.status));
        const current = (await response.json()) as EngineeringSummary;
        if (cancelled) return;
        const sample = toSample(previous.current, current);
        previous.current = current;
        setSummary(current);
        setOnline(true);
        if (sample) setHistory((h) => pushSample(h, sample));
      } catch {
        if (!cancelled) setOnline(false);
      }
    };
    poll();
    const timer = setInterval(poll, POLL_MS);
    return () => {
      cancelled = true;
      clearInterval(timer);
    };
  }, []);

  return { summary, history, online };
}

function Tile({
  label,
  value,
  unit,
  series,
  hint,
}: {
  label: string;
  value: string;
  unit?: string;
  series: number[];
  hint: string;
}) {
  const range =
    series.length > 1
      ? `Último minuto: mín. ${compact(Math.min(...series))}, máx. ${compact(Math.max(...series))}`
      : "Coletando…";
  return (
    <div className="rounded-lg border border-line bg-surface p-4" title={`${hint}\n${range}`}>
      <p className="text-xs text-muted">{label}</p>
      <p className="mt-1 font-sans text-2xl font-semibold tabular-nums">
        {value}
        {unit && <span className="ml-1 text-sm font-normal text-muted">{unit}</span>}
      </p>
      <div className="mt-3">
        <Sparkline values={series} />
      </div>
      <p className="mt-1 text-[11px] text-muted">{hint}</p>
    </div>
  );
}

function EventsByType({ byType }: { byType: Record<string, number> }) {
  const rows = Object.entries(byType).sort((a, b) => b[1] - a[1]);
  const max = Math.max(1, ...rows.map(([, n]) => n));
  return (
    <section className="rounded-lg border border-line bg-surface p-4" aria-labelledby="by-type">
      <h2 id="by-type" className="text-sm font-medium">
        Eventos publicados por tipo
      </h2>
      <p className="text-xs text-muted">Desde que o backend subiu</p>
      {rows.length === 0 ? (
        <p className="py-6 text-sm text-muted">Nenhum replay tocou ainda.</p>
      ) : (
        <ul className="mt-4 space-y-2.5">
          {rows.map(([type, count]) => (
            <li key={type} className="grid grid-cols-[8.5rem_1fr] items-center gap-3 text-xs" title={`${type}: ${count.toLocaleString("pt-BR")} eventos`}>
              <span className="font-mono text-muted">{type}</span>
              <span className="flex items-center gap-2">
                <span className="h-2 rounded-r bg-accent" style={{ width: `${Math.max(0.5, (count / max) * 85)}%` }} />
                <span className="font-mono tabular-nums">{compact(count)}</span>
              </span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export function EngineeringDashboard() {
  const { summary, history, online } = useEngineering();
  const series = (pick: (s: EngineeringSample) => number | null) => history.map((s) => pick(s) ?? 0);

  return (
    <>
      <p className="mt-4 flex items-center gap-2 text-xs text-muted" role="status">
        <span className={`size-2 rounded-full ${online ? "bg-flag-green" : "bg-flag-red"}`} aria-hidden />
        {online ? "Atualiza a cada segundo" : "Sem resposta do backend: tentando de novo"}
        {summary && online && <span>· backend no ar há {duration(summary.uptimeSeconds)}</span>}
      </p>

      <div className="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <Tile
          label="Eventos publicados"
          value={compact(recentAverage(series((s) => s.publishedPerSecond)))}
          unit="/s"
          series={series((s) => s.publishedPerSecond)}
          hint="Replay → stream de eventos no Redis (média de 5 s)"
        />
        <Tile
          label="Eventos processados"
          value={compact(recentAverage(series((s) => s.processedPerSecond)))}
          unit="/s"
          series={series((s) => s.processedPerSecond)}
          hint="Lidos, aplicados e confirmados com ACK (média de 5 s)"
        />
        <Tile
          label="Atraso dos processadores"
          value={compact(summary?.consumerLag ?? 0)}
          unit="eventos"
          series={series((s) => s.consumerLag)}
          hint="Ainda não entregues + entregues sem ACK"
        />
        <Tile
          label="Conexões WebSocket"
          value={String(summary?.wsConnections ?? 0)}
          series={series((s) => s.wsConnections)}
          hint="Navegadores assistindo agora"
        />
        <Tile
          label="Salas abertas"
          value={String(summary?.activeRooms ?? 0)}
          series={series((s) => s.activeRooms)}
          hint="Cada uma com seu relógio, numa virtual thread"
        />
        <Tile
          label="Lote do processador (p95)"
          value={summary?.processingP95Ms != null ? summary.processingP95Ms.toLocaleString("pt-BR") : "—"}
          unit="ms"
          series={series((s) => s.processingP95Ms)}
          hint="Aplicar o lote + gravar no Redis (MULTI/EXEC)"
        />
      </div>

      <div className="mt-4 grid gap-4 lg:grid-cols-[2fr_1fr]">
        <EventsByType byType={summary?.eventsPublishedByType ?? {}} />
        <section className="rounded-lg border border-line bg-surface p-4 text-sm" aria-labelledby="system">
          <h2 id="system" className="font-medium">
            Sistema
          </h2>
          <dl className="mt-3 space-y-2">
            {[
              ["Eventos publicados", compact(summary?.eventsPublished ?? 0)],
              ["Eventos processados", compact(summary?.eventsProcessed ?? 0)],
              ["Lotes processados", compact(summary?.processingBatches ?? 0)],
              [
                "Lote médio",
                summary?.processingMeanMs != null ? `${summary.processingMeanMs.toLocaleString("pt-BR")} ms` : "—",
              ],
              ["Memória heap", summary ? `${Math.round(summary.heapUsedBytes / 1024 / 1024)} MB` : "—"],
            ].map(([label, value]) => (
              <div key={label} className="flex justify-between gap-4">
                <dt className="text-muted">{label}</dt>
                <dd className="font-mono tabular-nums">{value}</dd>
              </div>
            ))}
          </dl>
          <p className="mt-4 text-xs text-muted">
            Todas as métricas, no formato do Prometheus, ficam em <code className="font-mono">/actuator/prometheus</code>{" "}
            no backend.
          </p>
        </section>
      </div>
    </>
  );
}
