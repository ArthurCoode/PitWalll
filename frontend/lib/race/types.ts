// Contrato das mensagens do WebSocket (docs/plano.md, seção 5).

export type TrackStatus =
  | "GREEN"
  | "SAFETY_CAR"
  | "SAFETY_CAR_ENDING"
  | "VIRTUAL_SAFETY_CAR"
  | "VIRTUAL_SAFETY_CAR_ENDING"
  | "RED_FLAG"
  | "CHEQUERED";

export interface Weather {
  airTemperature: number | null;
  trackTemperature: number | null;
  humidity: number | null;
  rainfall: number | null;
  windSpeed: number | null;
}

export interface DriverState {
  driverNumber: number;
  position: number | null;
  gapToLeader: number | null;
  interval: number | null;
  lapsDown: number | null;
  lap: number | null;
  lastLap: number | null;
  bestLap: number | null;
  compound: string | null;
  tyreAge: number | null;
  stint: number | null;
  pitStops: number | null;
  pace: number | null;
  paceDelta: number | null;
  degradation: number | null;
  lapsToCatch: number | null;
  /** Voltas até a janela de pit abrir; 0 = aberta. */
  pitWindow: number | null;
  retired: boolean;
}

export type InsightType = "UNDERCUT_THREAT" | "PIT_WINDOW_OPEN" | "RETIREMENT";

export interface RaceControlItem {
  kind: "RACE_CONTROL";
  seq: number;
  virtualTime?: string | null;
  category: string | null;
  flag: string | null;
  message: string;
  lapNumber: number | null;
  driverNumber: number | null;
}

export interface InsightItem {
  kind: "INSIGHT";
  seq: number;
  virtualTime?: string | null;
  type: InsightType;
  driverNumber: number;
  target: number | null;
  lap?: number | null;
  interval?: number;
  tyreAge?: number;
  degradation?: number;
  targetDegradation?: number;
  lapsCompleted?: number;
  text: string;
}

export type FeedItem = RaceControlItem | InsightItem;

export interface ReplayStatus {
  roomId: string;
  sessionKey: number;
  playing: boolean;
  speed: number;
  virtualTime: string;
  finished: boolean;
  epoch: number;
}

interface Sequenced {
  v: number;
  epoch: number;
  seq: number;
  virtualTime?: string | null;
}

export type ServerMessage =
  | (Sequenced & {
      kind: "SNAPSHOT";
      race: { trackStatus: TrackStatus | null; weather: Weather | null };
      drivers: DriverState[];
      feed?: FeedItem[];
    })
  | (Sequenced & { kind: "DRIVER_UPDATE"; driverNumber: number; changes: Partial<DriverState> })
  | (Sequenced & { kind: "TRACK_STATUS"; status: TrackStatus })
  | (Sequenced & { kind: "WEATHER"; weather: Weather })
  | (Sequenced & Omit<RaceControlItem, "seq" | "virtualTime">)
  | (Sequenced & Omit<InsightItem, "seq" | "virtualTime">)
  | (Sequenced & { kind: "POSITIONS"; samples: unknown[] })
  | ({ v: number; kind: "REPLAY_STATUS" } & ReplayStatus)
  | { v: number; kind: "ERROR"; message: string };

export type ClientCommand =
  | { cmd: "PLAY" }
  | { cmd: "PAUSE" }
  | { cmd: "SPEED"; value: number }
  | { cmd: "SEEK"; lap: number }
  | { cmd: "RESYNC" };

export const SPEEDS = [1, 2, 5, 10] as const;
