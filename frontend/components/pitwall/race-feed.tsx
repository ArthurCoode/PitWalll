"use client";

import { useState } from "react";

import type { DriverInfo } from "@/lib/api";
import { clock } from "@/lib/format";
import { translateRaceControl, type RaceControlTopic } from "@/lib/race-control";
import type { FeedItem, InsightItem } from "@/lib/race/types";
import { Panel } from "./panel";

const FLAG: Record<string, string> = {
  GREEN: "bg-flag-green",
  CLEAR: "bg-flag-green",
  YELLOW: "bg-flag-yellow",
  "DOUBLE YELLOW": "bg-flag-yellow",
  RED: "bg-flag-red",
  CHEQUERED: "bg-foreground",
  BLUE: "bg-[var(--tyre-wet)]",
};

const INSIGHT_LABEL: Record<InsightItem["type"], string> = {
  UNDERCUT_THREAT: "Undercut",
  PIT_WINDOW_OPEN: "Janela de pit",
  RETIREMENT: "Abandono",
};

const TOPIC_LABEL: Record<RaceControlTopic, string> = {
  stewards: "Comissários",
  flag: "Bandeira",
  "safety-car": "Safety car",
  drs: "DRS",
  "track-limits": "Limite de pista",
  pit: "Boxes",
  session: "Sessão",
  info: "Direção",
};

/** Texto do insight com as siglas dos pilotos (o servidor manda só números). */
export function insightText(item: InsightItem, drivers: Record<number, DriverInfo>): string {
  const name = (n: number | null | undefined) => (n == null ? "?" : (drivers[n]?.acronym ?? `#${n}`));
  switch (item.type) {
    case "UNDERCUT_THREAT":
      return `${name(item.driverNumber)} a ${item.interval?.toFixed(1)} s de ${name(item.target)}, pneu com ${item.tyreAge} voltas e degradando ${item.degradation?.toFixed(2)} s/volta contra ${item.targetDegradation?.toFixed(2)}. Parar primeiro pode render a posição.`;
    case "PIT_WINDOW_OPEN":
      return `Janela aberta para ${name(item.driverNumber)}: com ${item.tyreAge} voltas, o desgaste acumulado já supera o custo de uma parada.`;
    case "RETIREMENT":
      return `${name(item.driverNumber)} parou de completar voltas (última: ${item.lapsCompleted}).`;
  }
}

type Filter = "all" | "insights" | "race-control";

const FILTERS: { value: Filter; label: string }[] = [
  { value: "all", label: "Tudo" },
  { value: "insights", label: "Alertas" },
  { value: "race-control", label: "Direção de prova" },
];

export function RaceFeed({ feed, drivers }: { feed: FeedItem[]; drivers: Record<number, DriverInfo> }) {
  const [filter, setFilter] = useState<Filter>("all");
  const items = [...feed]
    .reverse()
    .filter((i) => filter === "all" || (filter === "insights" ? i.kind === "INSIGHT" : i.kind === "RACE_CONTROL"));
  const newest = feed.at(-1)?.seq;

  return (
    <Panel
      title="Direção de prova e alertas"
      actions={
        <div className="flex rounded-md border border-line p-0.5" role="group" aria-label="Filtrar o feed">
          {FILTERS.map((f) => (
            <button
              key={f.value}
              type="button"
              aria-pressed={filter === f.value}
              onClick={() => setFilter(f.value)}
              className={`rounded px-2 py-0.5 text-[11px] transition-colors ${filter === f.value ? "bg-surface-3 text-foreground" : "text-muted hover:text-foreground"}`}
            >
              {f.label}
            </button>
          ))}
        </div>
      }
    >
      {items.length === 0 ? (
        <p className="px-4 py-6 text-sm text-muted">Nada por enquanto.</p>
      ) : (
        <ol className="max-h-[22rem] divide-y divide-line/60 overflow-y-auto" aria-live="polite" aria-relevant="additions">
          {items.map((item) => (
            <li key={item.seq} className={`flex gap-3 px-4 py-2.5 text-sm ${item.seq === newest ? "flash" : ""}`}>
              <span className="w-16 shrink-0 pt-0.5 font-mono text-xs text-muted tabular-nums">{clock(item.virtualTime)}</span>
              {item.kind === "INSIGHT" ? (
                <span className="min-w-0">
                  <span
                    className={`mr-2 rounded px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide ${
                      item.type === "RETIREMENT" ? "bg-flag-red/15 text-flag-red" : "bg-accent/15 text-accent"
                    }`}
                  >
                    {INSIGHT_LABEL[item.type]}
                  </span>
                  {insightText(item, drivers)}
                </span>
              ) : (
                <RaceControl message={item.message} flag={item.flag} />
              )}
            </li>
          ))}
        </ol>
      )}
    </Panel>
  );
}

function RaceControl({ message, flag }: { message: string; flag: string | null }) {
  const translated = translateRaceControl(message);
  return (
    <span className="flex min-w-0 gap-2" title={message}>
      <span
        className={`mt-1 size-2.5 shrink-0 rounded-sm ${flag ? (FLAG[flag] ?? "bg-muted") : "bg-line-strong"}`}
        aria-label={flag ? `Bandeira ${flag.toLowerCase()}` : undefined}
      />
      <span className="min-w-0">
        <span className="mr-2 text-[10px] font-semibold uppercase tracking-wide text-muted">{TOPIC_LABEL[translated.topic]}</span>
        <span className="text-foreground/90">{translated.text}</span>
      </span>
    </span>
  );
}
