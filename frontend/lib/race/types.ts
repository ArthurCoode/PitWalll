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
}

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
    })
  | (Sequenced & { kind: "DRIVER_UPDATE"; driverNumber: number; changes: Partial<DriverState> })
  | (Sequenced & { kind: "TRACK_STATUS"; status: TrackStatus })
  | (Sequenced & { kind: "WEATHER"; weather: Weather })
  | (Sequenced & {
      kind: "RACE_CONTROL";
      category: string | null;
      flag: string | null;
      message: string;
      lapNumber: number | null;
    })
  | (Sequenced & { kind: "POSITIONS"; samples: unknown[] })
  | ({ v: number; kind: "REPLAY_STATUS" } & ReplayStatus)
  | { v: number; kind: "ERROR"; message: string };

export type ClientCommand =
  | { cmd: "PLAY" }
  | { cmd: "PAUSE" }
  | { cmd: "SPEED"; value: number }
  | { cmd: "RESYNC" };

export const SPEEDS = [1, 2, 5, 10] as const;
