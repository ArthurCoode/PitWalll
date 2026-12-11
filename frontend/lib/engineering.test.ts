import { describe, expect, it } from "vitest";

import {
  compact,
  HISTORY_SIZE,
  pushSample,
  ratePerSecond,
  recentAverage,
  toSample,
  type EngineeringSummary,
} from "./engineering";

const summary = (timestamp: string, published: number, processed: number): EngineeringSummary => ({
  timestamp,
  eventsPublished: published,
  eventsPublishedByType: {},
  eventsProcessed: processed,
  consumerLag: 12,
  wsConnections: 2,
  activeRooms: 1,
  processingBatches: 0,
  processingMeanMs: null,
  processingP95Ms: 1.5,
  heapUsedBytes: 0,
  uptimeSeconds: 10,
});

describe("engineering", () => {
  it("calcula as taxas pela diferença entre duas leituras", () => {
    const sample = toSample(summary("2026-01-01T00:00:00Z", 100, 90), summary("2026-01-01T00:00:02Z", 700, 590));
    expect(sample?.publishedPerSecond).toBe(300);
    expect(sample?.processedPerSecond).toBe(250);
    expect(sample?.consumerLag).toBe(12);
  });

  it("a primeira leitura ainda não tem taxa", () => {
    expect(toSample(null, summary("2026-01-01T00:00:00Z", 1, 1))).toBeNull();
  });

  it("contador que diminuiu (backend reiniciou) dá taxa 0, não negativa", () => {
    expect(ratePerSecond(5000, 20, 1)).toBe(0);
  });

  it("guarda só o último minuto", () => {
    let history = [] as ReturnType<typeof pushSample>;
    for (let i = 0; i < HISTORY_SIZE + 5; i++) {
      history = pushSample(history, { at: i, publishedPerSecond: i, processedPerSecond: i, consumerLag: 0, wsConnections: 0, activeRooms: 0, processingP95Ms: null });
    }
    expect(history).toHaveLength(HISTORY_SIZE);
    expect(history[0].at).toBe(5);
  });

  it("o número em destaque é a média dos últimos 5 s", () => {
    expect(recentAverage([1000, 700, 900, 800, 850, 750])).toBe(800);
    expect(recentAverage([])).toBe(0);
  });

  it("formata números grandes de forma compacta", () => {
    expect(compact(1234)).toBe("1.234");
    expect(compact(12_900)).toBe("12,9 mil");
    expect(compact(4_200_000)).toBe("4,2 mi");
  });
});
