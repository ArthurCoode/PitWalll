import { describe, expect, it } from "vitest";

import { PlaybackClock, PositionBuffer } from "./positions";

const at = (ms: number) => new Date(Date.UTC(2025, 10, 9, 17, 0, 0) + ms).toISOString();
const T0 = Date.parse(at(0));

describe("PositionBuffer", () => {
  it("interpola entre amostras consecutivas do mesmo carro", () => {
    const buffer = new PositionBuffer();
    // Uma curva em L: (10,10) → (110,10) → (110,110). Interpolar entre o primeiro e o último ponto
    // cortaria a curva passando por (60,60).
    buffer.add([
      { t: at(0), cars: [{ n: 4, x: 10, y: 10 }] },
      { t: at(1000), cars: [{ n: 4, x: 110, y: 10 }] },
      { t: at(2000), cars: [{ n: 4, x: 110, y: 110 }] },
    ]);

    expect(buffer.positionAt(4, T0 + 500)).toEqual({ x: 60, y: 10 });
    expect(buffer.positionAt(4, T0 + 1500)).toEqual({ x: 110, y: 60 });
  });

  it("não extrapola além da última amostra e ignora repetidas", () => {
    const buffer = new PositionBuffer();
    buffer.add([{ t: at(0), cars: [{ n: 1, x: 10, y: 10 }] }]);
    buffer.add([{ t: at(0), cars: [{ n: 1, x: 999, y: 999 }] }]);

    expect(buffer.positionAt(1, T0 + 5000)).toMatchObject({ x: 10, y: 10 });
    expect(buffer.positionAt(2, T0)).toBeNull();
  });

  it("ignora leituras nulas ou em (0, 0)", () => {
    const buffer = new PositionBuffer();
    buffer.add([{ t: at(0), cars: [{ n: 1, x: 0, y: 0 }, { n: 2, x: null, y: 5 }] }]);

    expect(buffer.latest()).toBeNull();
  });

  it("descarta histórico antigo mas mantém a amostra anterior ao instante", () => {
    const buffer = new PositionBuffer();
    buffer.add([0, 10_000, 40_000, 41_000].map((ms) => ({ t: at(ms), cars: [{ n: 1, x: ms, y: 0 }] })));

    buffer.prune(T0 + 40_500);

    expect(buffer.positionAt(1, T0 + 40_500)).toEqual({ x: 40_500, y: 0 });
    expect(buffer.positionAt(1, T0)).toMatchObject({ x: 10_000 });
  });
});

describe("PlaybackClock", () => {
  it("começa atrás da amostra mais recente, proporcional à velocidade", () => {
    const clock = new PlaybackClock();
    expect(clock.advance(16, T0 + 10_000, 10, true)).toBe(T0 + 10_000 - 6_000);
  });

  it("anda à velocidade do replay e nunca passa da amostra mais recente", () => {
    const clock = new PlaybackClock();
    const start = clock.advance(16, T0 + 10_000, 1, true)!;
    const next = clock.advance(100, T0 + 10_000, 1, true)!;
    expect(next).toBeGreaterThan(start);
    for (let i = 0; i < 200; i++) clock.advance(100, T0 + 10_000, 1, true);
    expect(clock.advance(100, T0 + 10_000, 1, true)).toBeLessThanOrEqual(T0 + 10_000);
  });

  it("pula direto quando o alvo fica muito longe", () => {
    const clock = new PlaybackClock();
    clock.advance(16, T0, 1, true);
    expect(clock.advance(16, T0 + 600_000, 1, true)).toBe(T0 + 600_000 - 600);
  });

  it("a direção segue o movimento, com y invertido para o SVG", () => {
    const buffer = new PositionBuffer();
    const at = (ms: number) => new Date(Date.UTC(2025, 0, 1, 12, 0, 0, ms)).toISOString();
    buffer.add([
      // (0, 0) é falha de leitura e o buffer descarta; por isso os carros partem de (10, 10).
      { t: at(0), cars: [{ n: 1, x: 10, y: 10 }, { n: 2, x: 10, y: 10 }, { n: 3, x: 50, y: 50 }] },
      { t: at(1000), cars: [{ n: 1, x: 110, y: 10 }, { n: 2, x: 10, y: 110 }, { n: 3, x: 51, y: 50 }] },
    ]);
    const mid = Date.parse(at(500));
    expect(buffer.headingAt(1, mid)).toBeCloseTo(0, 6); // para a direita
    expect(buffer.headingAt(2, mid)).toBeCloseTo(-90, 6); // y da OpenF1 sobe = para cima no SVG
    expect(buffer.headingAt(3, mid)).toBeNull(); // quase parado
  });
});
