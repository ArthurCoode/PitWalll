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
