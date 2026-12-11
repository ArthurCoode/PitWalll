/** Resumo de GET /api/engineering (contadores acumulados desde que o backend subiu). */
export interface EngineeringSummary {
  timestamp: string;
  eventsPublished: number;
  eventsPublishedByType: Record<string, number>;
  eventsProcessed: number;
  consumerLag: number;
  wsConnections: number;
  activeRooms: number;
  processingBatches: number;
  processingMeanMs: number | null;
  processingP95Ms: number | null;
  heapUsedBytes: number;
  uptimeSeconds: number;
}

/** Um ponto da série mostrada na página: taxas calculadas entre duas leituras. */
export interface EngineeringSample {
  at: number;
  publishedPerSecond: number;
  processedPerSecond: number;
  consumerLag: number;
  wsConnections: number;
  activeRooms: number;
  processingP95Ms: number | null;
}

/** Pontos guardados (1 por segundo = último minuto). */
export const HISTORY_SIZE = 60;

/**
 * Taxa de um contador entre duas leituras. Se o contador diminuiu, o backend reiniciou:
 * a taxa daquele intervalo é desconhecida, então vira 0 em vez de um número negativo.
 */
export function ratePerSecond(previous: number, current: number, seconds: number): number {
  if (seconds <= 0 || current < previous) return 0;
  return (current - previous) / seconds;
}

/** Ponto novo a partir da leitura anterior (null na primeira: ainda não há taxa). */
export function toSample(previous: EngineeringSummary | null, current: EngineeringSummary): EngineeringSample | null {
  if (!previous) return null;
  const seconds = (Date.parse(current.timestamp) - Date.parse(previous.timestamp)) / 1000;
  return {
    at: Date.parse(current.timestamp),
    publishedPerSecond: ratePerSecond(previous.eventsPublished, current.eventsPublished, seconds),
    processedPerSecond: ratePerSecond(previous.eventsProcessed, current.eventsProcessed, seconds),
    consumerLag: current.consumerLag,
    wsConnections: current.wsConnections,
    activeRooms: current.activeRooms,
    processingP95Ms: current.processingP95Ms,
  };
}

/** Amostras usadas no número em destaque das taxas. */
export const RATE_WINDOW = 5;

/**
 * Média das últimas {@link RATE_WINDOW} amostras. A taxa de 1 s oscila: o replay publica em ticks
 * de 100 ms e o processador consome em lotes de até 500, então cada janela de 1 s corta esses ciclos
 * num ponto diferente. Em 5 s, publicados e processados convergem.
 */
export function recentAverage(values: number[], window = RATE_WINDOW): number {
  const recent = values.slice(-window);
  return recent.length === 0 ? 0 : recent.reduce((a, b) => a + b, 0) / recent.length;
}

export function pushSample(history: EngineeringSample[], sample: EngineeringSample): EngineeringSample[] {
  return [...history, sample].slice(-HISTORY_SIZE);
}

/** 1234 → "1.234"; 12900 → "12,9 mil"; 4200000 → "4,2 mi". */
export function compact(value: number): string {
  if (value >= 1_000_000) return `${(value / 1_000_000).toLocaleString("pt-BR", { maximumFractionDigits: 1 })} mi`;
  if (value >= 10_000) return `${(value / 1_000).toLocaleString("pt-BR", { maximumFractionDigits: 1 })} mil`;
  return Math.round(value).toLocaleString("pt-BR");
}

export function duration(seconds: number): string {
  const h = Math.floor(seconds / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  const s = Math.floor(seconds % 60);
  return h > 0 ? `${h} h ${m} min` : m > 0 ? `${m} min ${s} s` : `${s} s`;
}
