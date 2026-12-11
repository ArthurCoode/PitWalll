import type { DriverInfo } from "@/lib/api";
import { clock } from "@/lib/format";
import type { FeedItem, InsightItem } from "@/lib/race/types";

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

export function RaceFeed({ feed, drivers }: { feed: FeedItem[]; drivers: Record<number, DriverInfo> }) {
  const items = [...feed].reverse();
  return (
    <section className="rounded-lg border border-line bg-surface" aria-label="Direção de prova e alertas">
      <h2 className="border-b border-line px-4 py-2 text-[11px] font-medium uppercase tracking-wider text-muted">
        Direção de prova e alertas
      </h2>
      {items.length === 0 ? (
        <p className="px-4 py-6 text-sm text-muted">Nada por enquanto.</p>
      ) : (
        <ol className="max-h-80 divide-y divide-line/60 overflow-y-auto">
          {items.map((item) => (
            <li key={item.seq} className="flex gap-3 px-4 py-2.5 text-sm">
              <span className="w-16 shrink-0 pt-0.5 font-mono text-xs text-muted tabular-nums">
                {clock(item.virtualTime)}
              </span>
              {item.kind === "INSIGHT" ? (
                <span>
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
                <span className="flex gap-2">
                  {item.flag && (
                    <span
                      className={`mt-1 size-2.5 shrink-0 rounded-sm ${FLAG[item.flag] ?? "bg-muted"}`}
                      title={`Bandeira ${item.flag.toLowerCase()}`}
                    />
                  )}
                  <span className="text-foreground/90">{item.message}</span>
                </span>
              )}
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}
