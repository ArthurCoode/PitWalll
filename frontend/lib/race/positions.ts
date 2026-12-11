// Posições do mapa: guardadas fora do React (60 quadros por segundo não podem virar 60 renders).

export interface Point {
  x: number;
  y: number;
}

interface Sample extends Point {
  t: number;
}

export interface PositionsSample {
  t: string;
  cars: { n: number; x: number | null; y: number | null }[];
}

/** Quanto histórico manter por carro (tempo virtual). */
const KEEP_MS = 30_000;

/**
 * Amostras de posição por carro, em ordem de tempo virtual.
 *
 * Cada carro tem os próprios instantes (a OpenF1 amostra ~3,7 Hz por carro, sem sincronia), então a
 * interpolação é feita por carro, sempre entre duas amostras consecutivas. Assim, em 10x, quando
 * um lote cobre 2,5 s de corrida, o carro percorre a curva ponto a ponto em vez de cortá-la.
 */
export class PositionBuffer {
  private readonly cars = new Map<number, Sample[]>();
  private newest = Number.NEGATIVE_INFINITY;

  add(samples: PositionsSample[]): void {
    for (const sample of samples) {
      const t = Date.parse(sample.t);
      for (const car of sample.cars) {
        if (car.x == null || car.y == null || (car.x === 0 && car.y === 0)) continue;
        let list = this.cars.get(car.n);
        if (!list) {
          list = [];
          this.cars.set(car.n, list);
        }
        // Repetida (reenvio) ou fora de ordem: ignora.
        if (list.length > 0 && t <= list[list.length - 1].t) continue;
        list.push({ t, x: car.x, y: car.y });
        if (t > this.newest) this.newest = t;
      }
    }
  }

  /** Instante virtual da amostra mais recente (ms), ou null se não há nenhuma. */
  latest(): number | null {
    return Number.isFinite(this.newest) ? this.newest : null;
  }

  /**
   * Posição do carro no instante t: interpolação linear entre as amostras vizinhas. Antes da
   * primeira, fica na primeira; depois da última, fica parado na última (nunca extrapola).
   */
  positionAt(driverNumber: number, t: number): Point | null {
    const list = this.cars.get(driverNumber);
    if (!list || list.length === 0) return null;
    if (t <= list[0].t) return list[0];
    const last = list[list.length - 1];
    if (t >= last.t) return last;

    let lo = 0;
    let hi = list.length - 1;
    while (hi - lo > 1) {
      const mid = (lo + hi) >> 1;
      if (list[mid].t <= t) lo = mid;
      else hi = mid;
    }
    const a = list[lo];
    const b = list[hi];
    const f = (t - a.t) / (b.t - a.t);
    return { x: a.x + (b.x - a.x) * f, y: a.y + (b.y - a.y) * f };
  }

  /**
   * Direção do movimento no instante t, em graus no sistema do SVG (y para baixo; 0 = para a direita).
   * Usa a posição `spanMs` antes e depois de t, o que suaviza o ruído das amostras. Parado (menos de
   * `minDistance` entre os dois pontos), devolve null e quem desenha mantém a direção anterior.
   */
  headingAt(driverNumber: number, t: number, spanMs = 350, minDistance = 5): number | null {
    const a = this.positionAt(driverNumber, t - spanMs);
    const b = this.positionAt(driverNumber, t + spanMs);
    if (!a || !b) return null;
    const dx = b.x - a.x;
    const dy = b.y - a.y;
    if (Math.hypot(dx, dy) < minDistance) return null;
    return (Math.atan2(-dy, dx) * 180) / Math.PI;
  }

  /** Descarta histórico antigo, mantendo sempre a última amostra anterior a t. */
  prune(t: number): void {
    const limit = t - KEEP_MS;
    for (const list of this.cars.values()) {
      let drop = 0;
      while (drop < list.length - 1 && list[drop + 1].t <= limit) drop++;
      if (drop > 0) list.splice(0, drop);
    }
  }

  clear(): void {
    this.cars.clear();
    this.newest = Number.NEGATIVE_INFINITY;
  }
}

/**
 * Relógio de reprodução do mapa, em tempo virtual.
 *
 * As amostras chegam em lotes (a cada 250 ms reais), então desenhar "agora" deixaria os carros
 * parados esperando o próximo lote. O relógio anda à velocidade do replay, mas mira um alvo
 * um pouco atrás da amostra mais recente (atraso proporcional à velocidade) e corrige a deriva
 * aos poucos. Se o alvo ficar muito longe (reconexão, SEEK), pula direto.
 */
export class PlaybackClock {
  private time: number | null = null;

  /** Atraso em tempo real: cobre o lote de 250 ms, o tick do replay e a rede. */
  static readonly DELAY_REAL_MS = 600;

  advance(dtRealMs: number, latest: number | null, speed: number, playing: boolean): number | null {
    if (latest == null) return this.time;
    const target = latest - PlaybackClock.DELAY_REAL_MS * speed;
    if (this.time == null || Math.abs(target - this.time) > Math.max(5_000, 3_000 * speed)) {
      this.time = target;
      return this.time;
    }
    if (playing) this.time += dtRealMs * speed;
    // Converge para o alvo em ~0,5 s sem tranco.
    this.time += (target - this.time) * Math.min(1, (dtRealMs / 1000) * 2);
    this.time = Math.min(this.time, latest);
    return this.time;
  }

  reset(): void {
    this.time = null;
  }
}
