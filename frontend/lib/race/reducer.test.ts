import { describe, expect, it } from "vitest";

import { initialRaceState, reduce, standings, type RaceState } from "./reducer";
import type { ServerMessage } from "./types";

const snapshot = (seq: number, epoch = 0): ServerMessage => ({
  v: 1,
  epoch,
  seq,
  kind: "SNAPSHOT",
  virtualTime: "2025-11-09T17:30:00Z",
  race: { trackStatus: "GREEN", weather: null },
  drivers: [
    { ...driver(4), position: 1 },
    { ...driver(81), position: 2 },
  ],
});

const update = (seq: number, driverNumber: number, changes: object, epoch = 0): ServerMessage => ({
  v: 1,
  epoch,
  seq,
  kind: "DRIVER_UPDATE",
  driverNumber,
  changes,
});

function driver(driverNumber: number) {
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

function apply(state: RaceState, ...messages: ServerMessage[]) {
  let resync = false;
  for (const message of messages) {
    const result = reduce(state, message, 1000);
    state = result.state;
    resync ||= result.resync;
  }
  return { state, resync };
}

describe("reduce", () => {
  it("ignora deltas antes do snapshot", () => {
    const { state } = apply(initialRaceState, update(1, 4, { lastLap: 72.4 }));
    expect(state.ready).toBe(false);
    expect(state.drivers).toEqual({});
  });

  it("aplica deltas contíguos depois do snapshot", () => {
    const { state, resync } = apply(
      initialRaceState,
      snapshot(10),
      update(11, 81, { interval: 1.25 }),
      update(12, 81, { lastLap: 72.418 }),
    );
    expect(resync).toBe(false);
    expect(state.seq).toBe(12);
    expect(state.drivers[81]).toMatchObject({ interval: 1.25, lastLap: 72.418, position: 2 });
  });

  it("descarta delta já contido no snapshot ou repetido", () => {
    const { state } = apply(initialRaceState, snapshot(10), update(10, 4, { position: 9 }), update(11, 4, { lap: 3 }));
    const again = reduce(state, update(11, 4, { lap: 99 }), 1000);
    expect(again.state.drivers[4]).toMatchObject({ position: 1, lap: 3 });
  });

  it("pede RESYNC ao detectar buraco e ignora o resto até o novo snapshot", () => {
    const gap = apply(initialRaceState, snapshot(10), update(12, 4, { lap: 5 }));
    expect(gap.resync).toBe(true);
    expect(gap.state.drivers[4].lap).toBeNull();

    const after = apply(gap.state, update(13, 4, { lap: 6 }));
    expect(after.state.drivers[4].lap).toBeNull();

    const recovered = apply(after.state, snapshot(13), update(14, 4, { lap: 7 }));
    expect(recovered.state.drivers[4].lap).toBe(7);
  });

  it("descarta mensagens de epoch anterior", () => {
    const { state } = apply(initialRaceState, snapshot(50, 2), update(51, 4, { lap: 8 }, 1));
    expect(state.seq).toBe(50);
  });

  it("registra ultrapassagens para a seta da tabela", () => {
    const { state } = apply(initialRaceState, snapshot(1), update(2, 81, { position: 1 }), update(3, 4, { position: 2 }));
    expect(state.moves[81]).toEqual({ direction: 1, at: 1000 });
    expect(state.moves[4]).toEqual({ direction: -1, at: 1000 });
    expect(standings(state.drivers).map((d) => d.driverNumber)).toEqual([81, 4]);
  });

  it("acumula direção de prova e insights no feed, a partir do feed do snapshot", () => {
    const withFeed: ServerMessage = {
      ...(snapshot(1) as Extract<ServerMessage, { kind: "SNAPSHOT" }>),
      feed: [{ kind: "RACE_CONTROL", seq: 1, category: "Flag", flag: "GREEN", message: "GREEN LIGHT", lapNumber: 1, driverNumber: null }],
    };
    const insight: ServerMessage = {
      v: 1,
      epoch: 0,
      seq: 2,
      kind: "INSIGHT",
      type: "RETIREMENT",
      driverNumber: 44,
      target: null,
      text: "Carro 44 parou",
    };
    const { state } = apply(initialRaceState, withFeed, insight);
    expect(state.feed.map((f) => f.kind)).toEqual(["RACE_CONTROL", "INSIGHT"]);
  });

  it("quem abandonou vai para o fim da classificação", () => {
    const { state } = apply(initialRaceState, snapshot(1), update(2, 4, { retired: true }));
    expect(standings(state.drivers).map((d) => d.driverNumber)).toEqual([81, 4]);
  });

  it("status de uma epoch nova pede RESYNC", () => {
    const status = (epoch: number): ServerMessage => ({
      v: 1,
      kind: "REPLAY_STATUS",
      roomId: "r",
      sessionKey: 9869,
      playing: true,
      speed: 5,
      virtualTime: "2025-11-09T17:31:00Z",
      finished: false,
      epoch,
    });
    const same = apply(initialRaceState, snapshot(1), status(0));
    expect(same.resync).toBe(false);
    expect(same.state.replay?.speed).toBe(5);
    expect(apply(same.state, status(1)).resync).toBe(true);
  });
});
