// Telemetria de uma volta: distância, delta entre duas voltas, minissetores e leituras de engenharia.
// Tudo aqui é cálculo puro sobre os dados do endpoint /telemetry.

export interface CarSample {
  /** Segundos desde o início da volta. */
  t: number;
  speed: number | null;
  rpm: number | null;
  gear: number | null;
  throttle: number | null;
  brake: number | null;
  drs: number | null;
}

export interface LocationSample {
  t: number;
  x: number;
  y: number;
}

export interface LapTelemetry {
  driverNumber: number;
  lapNumber: number;
  seconds: number;
  sector1: number | null;
  sector2: number | null;
  sector3: number | null;
  pitOutLap: boolean;
  compound: string | null;
  tyreAge: number | null;
  samples: CarSample[];
  locations: LocationSample[];
}

/** Canais da volta em arrays paralelos, com a distância percorrida em metros. */
export interface Trace {
  t: number[];
  d: number[];
  speed: number[];
  throttle: number[];
  brake: boolean[];
  gear: number[];
  rpm: number[];
  drs: boolean[];
  /** Comprimento da volta em metros (integrado da velocidade). */
  length: number;
  seconds: number;
}

/** DRS na OpenF1: 10, 12 e 14 = asa aberta; 8 = habilitado, ainda fechado. */
export function isDrsOpen(value: number | null): boolean {
  return value != null && value >= 10;
}

/**
 * Monta os canais e integra a velocidade (regra do trapézio) para obter a distância. A OpenF1 não
 * manda distância; integrar é o mesmo que as ferramentas de análise fazem. Pontos sintéticos em t=0 e
 * no fim da volta (com os valores da amostra mais próxima) fazem o tempo final bater com o tempo
 * oficial, e o delta entre duas voltas termina exatamente na diferença dos tempos.
 */
export function buildTrace(lap: LapTelemetry): Trace | null {
  const samples = lap.samples.filter((s) => s.speed != null).sort((a, b) => a.t - b.t);
  if (samples.length < 2) return null;
  const points = [...samples];
  if (points[0].t > 0) points.unshift({ ...points[0], t: 0 });
  const last = points[points.length - 1];
  if (last.t < lap.seconds) points.push({ ...last, t: lap.seconds });

  const trace: Trace = { t: [], d: [], speed: [], throttle: [], brake: [], gear: [], rpm: [], drs: [], length: 0, seconds: lap.seconds };
  let distance = 0;
  points.forEach((p, i) => {
    const speed = p.speed ?? 0;
    if (i > 0) {
      const prev = points[i - 1];
      distance += (((prev.speed ?? 0) + speed) / 2 / 3.6) * (p.t - prev.t);
    }
    trace.t.push(p.t);
    trace.d.push(distance);
    trace.speed.push(speed);
    trace.throttle.push(Math.min(100, Math.max(0, p.throttle ?? 0)));
    trace.brake.push((p.brake ?? 0) > 0);
    trace.gear.push(p.gear ?? 0);
    trace.rpm.push(p.rpm ?? 0);
    trace.drs.push(isDrsOpen(p.drs));
  });
  trace.length = distance;
  return trace;
}

/** Interpolação linear de y em x, com xs crescente; fora da faixa, o valor da ponta. */
export function interpolate(xs: number[], ys: number[], x: number): number {
  const n = xs.length;
  if (n === 0) return NaN;
  if (x <= xs[0]) return ys[0];
  if (x >= xs[n - 1]) return ys[n - 1];
  let lo = 0;
  let hi = n - 1;
  while (hi - lo > 1) {
    const mid = (lo + hi) >> 1;
    if (xs[mid] <= x) lo = mid;
    else hi = mid;
  }
  const span = xs[hi] - xs[lo];
  if (span === 0) return ys[lo];
  return ys[lo] + ((ys[hi] - ys[lo]) * (x - xs[lo])) / span;
}

/** Tempo em que o carro chegou a uma fração da volta (0 a 1). */
export function timeAtFraction(trace: Trace, fraction: number): number {
  return interpolate(trace.d, trace.t, fraction * trace.length);
}

/** Fração da volta (0 a 1) em que o carro estava num instante. */
export function fractionAtTime(trace: Trace, t: number): number {
  return trace.length === 0 ? 0 : interpolate(trace.t, trace.d, t) / trace.length;
}

/**
 * Delta de tempo da volta comparada para a de referência ao longo da volta: positivo = a comparada
 * está atrás. As duas voltas são alinhadas pela fração percorrida, não por metros absolutos, porque a
 * distância integrada varia alguns metros entre voltas (traçado e erro de amostragem).
 */
export function deltaSeries(ref: Trace, cmp: Trace, points = 300): { fraction: number[]; delta: number[] } {
  const fraction: number[] = [];
  const delta: number[] = [];
  for (let i = 0; i <= points; i++) {
    const f = i / points;
    fraction.push(f);
    delta.push(timeAtFraction(cmp, f) - timeAtFraction(ref, f));
  }
  return { fraction, delta };
}

export type MiniSectorWinner = "ref" | "cmp" | "even";

/** Quem foi mais rápido em cada trecho da volta (trechos de mesmo comprimento). Diferença menor que `tolerance` s = empate. */
export function miniSectors(ref: Trace, cmp: Trace, count = 24, tolerance = 0.005): MiniSectorWinner[] {
  const winners: MiniSectorWinner[] = [];
  for (let i = 0; i < count; i++) {
    const a = i / count;
    const b = (i + 1) / count;
    const refTime = timeAtFraction(ref, b) - timeAtFraction(ref, a);
    const cmpTime = timeAtFraction(cmp, b) - timeAtFraction(cmp, a);
    winners.push(Math.abs(refTime - cmpTime) < tolerance ? "even" : refTime < cmpTime ? "ref" : "cmp");
  }
  return winners;
}

export interface LapStats {
  topSpeed: number;
  minSpeed: number;
  /** Frações do tempo da volta (0 a 1). */
  fullThrottle: number;
  braking: number;
  drsOpen: number;
  gearShifts: number;
  /** Trechos de 1 s ou mais sem acelerar nem frear, acima de 200 km/h, terminando numa frenagem. */
  liftAndCoast: number;
}

const FULL_THROTTLE = 98;
const LIFT_MIN_SPEED = 200;
const LIFT_MIN_SECONDS = 1;

/**
 * Leituras de engenharia de uma volta. As frações são ponderadas pelo tempo (cada intervalo entre
 * amostras vale o estado da amostra inicial), porque a OpenF1 não amostra em intervalos fixos.
 *
 * "Tirar o pé antes da frenagem" (lift and coast) é uma estimativa: com ~4 amostras por segundo, só
 * trechos de 1 s ou mais são confiáveis. É o sinal típico de economia de combustível, de energia ou
 * de temperatura.
 */
export function lapStats(trace: Trace): LapStats {
  const n = trace.t.length;
  let full = 0;
  let braking = 0;
  let drs = 0;
  let shifts = 0;
  let lifts = 0;
  let liftStart: number | null = null;
  for (let i = 0; i < n; i++) {
    if (i > 0) {
      const dt = trace.t[i] - trace.t[i - 1];
      if (trace.throttle[i - 1] >= FULL_THROTTLE) full += dt;
      if (trace.brake[i - 1]) braking += dt;
      if (trace.drs[i - 1]) drs += dt;
      if (trace.gear[i] !== trace.gear[i - 1] && trace.gear[i] > 0 && trace.gear[i - 1] > 0) shifts++;
    }
    const coasting = trace.throttle[i] <= 1 && !trace.brake[i] && trace.speed[i] >= LIFT_MIN_SPEED;
    if (coasting) {
      liftStart ??= trace.t[i];
    } else {
      if (liftStart != null && trace.brake[i] && trace.t[i] - liftStart >= LIFT_MIN_SECONDS) lifts++;
      liftStart = null;
    }
  }
  const total = trace.seconds || 1;
  return {
    topSpeed: Math.max(...trace.speed),
    minSpeed: Math.min(...trace.speed.filter((_, i) => trace.t[i] > 0 && trace.t[i] < trace.seconds)),
    fullThrottle: full / total,
    braking: braking / total,
    drsOpen: drs / total,
    gearShifts: shifts,
    liftAndCoast: lifts,
  };
}

/**
 * Distância (m) dos limites de setor na volta de referência: onde o relógio da volta passou pelo fim
 * do setor 1 e do setor 2.
 */
export function sectorBoundaries(trace: Trace, lap: LapTelemetry): number[] {
  if (lap.sector1 == null || lap.sector2 == null) return [];
  return [lap.sector1, lap.sector1 + lap.sector2].map((t) => interpolate(trace.t, trace.d, t));
}
