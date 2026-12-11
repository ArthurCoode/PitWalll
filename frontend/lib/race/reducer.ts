import type { DriverState, FeedItem, ReplayStatus, ServerMessage, TrackStatus, Weather } from "./types";

/** Itens mantidos no feed (o servidor manda os últimos 40 no snapshot). */
export const FEED_SIZE = 40;

/** Mudança de posição recente, para a seta ▲▼ na tabela. */
export interface Move {
  direction: 1 | -1;
  at: number;
}

export interface RaceState {
  /** Recebeu um snapshot e está aplicando deltas. */
  ready: boolean;
  /** Detectou um buraco no seq: ignora deltas até o próximo snapshot. */
  awaitingSnapshot: boolean;
  epoch: number;
  seq: number;
  trackStatus: TrackStatus | null;
  weather: Weather | null;
  drivers: Record<number, DriverState>;
  moves: Record<number, Move>;
  /** Direção de prova e insights, do mais antigo para o mais recente. */
  feed: FeedItem[];
  replay: ReplayStatus | null;
  lastError: string | null;
}

export const initialRaceState: RaceState = {
  ready: false,
  awaitingSnapshot: false,
  epoch: 0,
  seq: 0,
  trackStatus: null,
  weather: null,
  drivers: {},
  moves: {},
  feed: [],
  replay: null,
  lastError: null,
};

export interface Reduced {
  state: RaceState;
  /** O cliente deve pedir um snapshot novo ({"cmd": "RESYNC"}). */
  resync: boolean;
}

/**
 * Aplica uma mensagem do servidor. Função pura: o mesmo estado e a mesma mensagem geram sempre o
 * mesmo resultado, o que permite testar as regras de seq e epoch sem WebSocket.
 *
 * Regras (docs/plano.md, seções 4.4 e 6.2):
 * - o SNAPSHOT substitui tudo e define o seq de partida;
 * - mensagem de epoch anterior é descartada;
 * - delta com seq <= último aplicado é descartado (já está contido no estado);
 * - delta com seq > último + 1 indica buraco: pede RESYNC e ignora o resto até o snapshot;
 * - status com epoch nova (SEEK): ignora deltas até o SNAPSHOT da época nova, que o servidor publica
 *   sozinho depois de reconstruir o estado. Se o próximo status chegar e ele ainda não veio, pede RESYNC.
 */
export function reduce(state: RaceState, message: ServerMessage, now: number): Reduced {
  switch (message.kind) {
    case "SNAPSHOT": {
      // Um snapshot de época anterior chegaria atrasado: o estado atual já é mais novo.
      if (state.ready && message.epoch < state.epoch) {
        return { state, resync: false };
      }
      const drivers: Record<number, DriverState> = {};
      for (const driver of message.drivers) {
        drivers[driver.driverNumber] = driver;
      }
      return {
        state: {
          ...state,
          ready: true,
          awaitingSnapshot: false,
          epoch: message.epoch,
          seq: message.seq,
          trackStatus: message.race.trackStatus,
          weather: message.race.weather,
          drivers,
          moves: {},
          feed: message.feed ?? [],
        },
        resync: false,
      };
    }
    case "REPLAY_STATUS": {
      const replay: ReplayStatus = {
        roomId: message.roomId,
        sessionKey: message.sessionKey,
        playing: message.playing,
        speed: message.speed,
        virtualTime: message.virtualTime,
        finished: message.finished,
        epoch: message.epoch,
      };
      // Uma epoch nova (SEEK) invalida o estado atual.
      const newEpoch = state.ready && replay.epoch > state.epoch;
      if (!newEpoch) {
        return { state: { ...state, replay }, resync: false };
      }
      if (!state.awaitingSnapshot) {
        return { state: { ...state, replay, awaitingSnapshot: true }, resync: false };
      }
      return { state: { ...state, replay }, resync: true };
    }
    case "ERROR":
      return { state: { ...state, lastError: message.message }, resync: false };
  }

  if (!state.ready || state.awaitingSnapshot || message.epoch < state.epoch || message.seq <= state.seq) {
    return { state, resync: false };
  }
  if (message.seq > state.seq + 1) {
    return { state: { ...state, awaitingSnapshot: true }, resync: true };
  }

  const next: RaceState = { ...state, seq: message.seq };
  switch (message.kind) {
    case "DRIVER_UPDATE": {
      const previous = state.drivers[message.driverNumber] ?? emptyDriver(message.driverNumber);
      const updated = { ...previous, ...message.changes };
      next.drivers = { ...state.drivers, [message.driverNumber]: updated };
      if (previous.position != null && updated.position != null && updated.position !== previous.position) {
        next.moves = {
          ...state.moves,
          [message.driverNumber]: { direction: updated.position < previous.position ? 1 : -1, at: now },
        };
      }
      break;
    }
    case "TRACK_STATUS":
      next.trackStatus = message.status;
      break;
    case "WEATHER":
      next.weather = message.weather;
      break;
    case "RACE_CONTROL":
    case "INSIGHT":
      next.feed = [...state.feed, message as FeedItem].slice(-FEED_SIZE);
      break;
    case "POSITIONS":
      // As amostras vão para o buffer do mapa, fora do estado; aqui só o seq avança.
      break;
  }
  return { state: next, resync: false };
}

function emptyDriver(driverNumber: number): DriverState {
  return {
    driverNumber,
    position: null,
    gapToLeader: null,
    interval: null,
    lapsDown: null,
    lap: null,
    lastLap: null,
    bestLap: null,
    compound: null,
    tyreAge: null,
    stint: null,
    pitStops: 0,
    pace: null,
    paceDelta: null,
    degradation: null,
    lapsToCatch: null,
    pitWindow: null,
    retired: false,
  };
}

/** Pilotos ordenados por posição; quem abandonou e quem não tem posição vão para o fim. */
export function standings(drivers: Record<number, DriverState>): DriverState[] {
  const rank = (d: DriverState) => (d.retired ? 1000 : 0) + (d.position ?? 999);
  return Object.values(drivers).sort((a, b) => rank(a) - rank(b));
}
