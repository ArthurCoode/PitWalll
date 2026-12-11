// Tipos e chamadas REST do backend.

export interface SessionSummary {
  sessionKey: number;
  meetingKey: number;
  year: number;
  circuit: string;
  sessionType: string;
  dateStart: string;
  imported: boolean;
  totalLaps: number | null;
}

export interface DriverInfo {
  driverNumber: number;
  acronym: string | null;
  fullName: string | null;
  teamName: string | null;
  teamColour: string | null;
}

export interface RoomSummary {
  id: string;
  sessionKey: number;
  playing: boolean;
  speed: number;
  virtualTime: string;
  finished: boolean;
}

export interface Track {
  sessionKey: number;
  driverNumber: number;
  lapNumber: number;
  points: { x: number; y: number }[];
}

/** URL do backend vista pelo servidor do Next (Server Components e rewrites). */
export function backendUrl(): string {
  return process.env.BACKEND_URL ?? "http://localhost:8090";
}

/** Mensagem legível de um ProblemDetail do backend. */
export async function problemMessage(response: Response): Promise<string> {
  try {
    const body = (await response.json()) as { detail?: string };
    if (body.detail) return body.detail;
  } catch {
    // corpo vazio ou não JSON
  }
  return `Erro ${response.status}`;
}

/** Um stint até onde a corrida já chegou (o servidor corta no tempo virtual da sala). */
export interface StintBar {
  driverNumber: number;
  stint: number;
  compound: string | null;
  lapStart: number;
  lapEnd: number;
  tyreAgeAtStart: number | null;
}

export interface LapInfo {
  lapNumber: number;
  completedAt: string;
  seconds: number;
  pitOutLap: boolean;
  stint: number | null;
  compound: string | null;
}

/** Nome da sessão em português. */
export function sessionTypeName(type: string | null | undefined): string {
  const names: Record<string, string> = {
    Race: "Corrida",
    Sprint: "Sprint",
    Qualifying: "Classificação",
    "Sprint Qualifying": "Classificação sprint",
    "Sprint Shootout": "Classificação sprint",
  };
  return type ? (names[type] ?? type) : "";
}

export interface GapPoint {
  driverNumber: number;
  lapNumber: number;
  /** Segundos atrás do primeiro carro a completar a volta. */
  gap: number;
}

export interface SectorTimes {
  driverNumber: number;
  lapNumber: number;
  sector1: number | null;
  sector2: number | null;
  sector3: number | null;
  personalBest1: number | null;
  personalBest2: number | null;
  personalBest3: number | null;
  sessionBest1: number | null;
  sessionBest2: number | null;
  sessionBest3: number | null;
}

export interface PitLossEstimate {
  /** Perda estimada de uma parada em segundos; null até haver paradas suficientes. */
  seconds: number | null;
  stops: number;
}
