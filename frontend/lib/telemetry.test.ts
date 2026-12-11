import { describe, expect, it } from "vitest";

import {
  buildTrace,
  deltaSeries,
  fractionAtTime,
  interpolate,
  lapStats,
  miniSectors,
  sectorBoundaries,
  type CarSample,
  type LapTelemetry,
} from "./telemetry";

function sample(t: number, speed: number, extra: Partial<CarSample> = {}): CarSample {
  return { t, speed, rpm: 11000, gear: 7, throttle: 100, brake: 0, drs: 0, ...extra };
}

function lap(seconds: number, samples: CarSample[], extra: Partial<LapTelemetry> = {}): LapTelemetry {
  return {
    driverNumber: 1,
    lapNumber: 10,
    seconds,
    sector1: null,
    sector2: null,
    sector3: null,
    pitOutLap: false,
    compound: "MEDIUM",
    tyreAge: 5,
    samples,
    locations: [],
    ...extra,
  };
}

/** Volta a velocidade constante: 180 km/h = 50 m/s. */
function constant(seconds: number, speed = 180): LapTelemetry {
  const samples: CarSample[] = [];
  for (let t = 0.25; t < seconds; t += 0.25) samples.push(sample(t, speed));
  return lap(seconds, samples);
}

describe("telemetria", () => {
  it("integra a velocidade em distância e fecha no tempo oficial", () => {
    const trace = buildTrace(constant(80))!;
    expect(trace.t[0]).toBe(0);
    expect(trace.t.at(-1)).toBe(80);
    expect(trace.length).toBeCloseTo(4000, 6);
  });

  it("sem amostras suficientes não há traço", () => {
    expect(buildTrace(lap(80, [sample(1, 200)]))).toBeNull();
  });

  it("interpola e prende nas pontas", () => {
    expect(interpolate([0, 10], [0, 100], 2.5)).toBe(25);
    expect(interpolate([0, 10], [0, 100], -1)).toBe(0);
    expect(interpolate([0, 10], [0, 100], 99)).toBe(100);
  });

  it("o delta termina na diferença dos tempos de volta", () => {
    const ref = buildTrace(constant(80))!;
    const cmp = buildTrace(constant(81))!;
    const { delta } = deltaSeries(ref, cmp, 100);
    expect(delta[0]).toBeCloseTo(0, 6);
    expect(delta[50]).toBeCloseTo(0.5, 6);
    expect(delta.at(-1)).toBeCloseTo(1, 6);
  });

  it("minissetores: o mais lento perde todos; voltas iguais empatam", () => {
    const ref = buildTrace(constant(80))!;
    expect(miniSectors(ref, buildTrace(constant(82))!, 8)).toEqual(Array(8).fill("ref"));
    expect(miniSectors(ref, buildTrace(constant(80))!, 4)).toEqual(Array(4).fill("even"));
  });

  it("posição no tempo vira fração da volta", () => {
    const trace = buildTrace(constant(80))!;
    expect(fractionAtTime(trace, 20)).toBeCloseTo(0.25, 6);
  });

  it("leituras: acelerador, freio, DRS, marchas e tirada de pé antes da frenagem", () => {
    // 0-4 s: acelerador a fundo com DRS; 4-5,5 s: sem acelerar nem frear a 250 km/h; 5,5-7 s: freando.
    const samples: CarSample[] = [
      sample(0, 300, { drs: 12 }),
      sample(2, 310, { drs: 12, gear: 8 }),
      sample(4, 260, { throttle: 0 }),
      sample(4.75, 250, { throttle: 0 }),
      sample(5.5, 200, { throttle: 0, brake: 100, gear: 6 }),
      sample(7, 120, { throttle: 0, brake: 100, gear: 3 }),
      sample(10, 150, { throttle: 60, gear: 4 }),
    ];
    const stats = lapStats(buildTrace(lap(10, samples))!);
    expect(stats.topSpeed).toBe(310);
    expect(stats.minSpeed).toBe(120);
    expect(stats.fullThrottle).toBeCloseTo(0.4, 6);
    expect(stats.braking).toBeCloseTo(0.45, 6);
    expect(stats.drsOpen).toBeCloseTo(0.4, 6);
    expect(stats.gearShifts).toBe(5); // 7→8→7→6→3→4
    expect(stats.liftAndCoast).toBe(1);
  });

  it("limites de setor viram distância na volta", () => {
    const trace = buildTrace(constant(80))!;
    const bounds = sectorBoundaries(trace, lap(80, [], { sector1: 20, sector2: 30, sector3: 30 }));
    expect(bounds[0]).toBeCloseTo(1000, 6);
    expect(bounds[1]).toBeCloseTo(2500, 6);
  });
});
