import { describe, expect, it } from "vitest";

import { projectRejoin, sectorColor, type FieldCar } from "./strategy";

function car(driverNumber: number, position: number, gapToLeader: number | null, extra: Partial<FieldCar> = {}): FieldCar {
  return { driverNumber, position, gapToLeader, lapsDown: null, retired: false, ...extra };
}

const FIELD = [
  car(1, 1, null),
  car(4, 2, 3.0),
  car(16, 3, 12.0),
  car(44, 4, 20.0),
  car(63, 5, 26.5),
  car(81, 6, 40.0),
  car(10, 7, null, { lapsDown: 1 }),
  car(18, 8, null, { retired: true }),
];

describe("se parar agora", () => {
  it("o líder com 22 s de perda volta entre o 4º e o 5º", () => {
    expect(projectRejoin(FIELD[0], FIELD, 22)).toEqual({
      position: 4,
      lost: 3,
      ahead: { driverNumber: 44, gap: 2 },
      behind: { driverNumber: 63, gap: 4.5 },
    });
  });

  it("quem tem folga maior que a perda não perde posição", () => {
    const rejoin = projectRejoin(FIELD[4], FIELD, 12)!; // 26,5 + 12 = 38,5, antes do 6º (40)
    expect(rejoin.position).toBe(5);
    expect(rejoin.lost).toBe(0);
    expect(rejoin.behind).toEqual({ driverNumber: 81, gap: 1.5 });
  });

  it("o último da volta do líder volta em último, sem ninguém atrás", () => {
    const rejoin = projectRejoin(FIELD[5], FIELD, 22)!;
    expect(rejoin.position).toBe(6);
    expect(rejoin.behind).toBeNull();
  });

  it("sem projeção para quem está com volta a menos ou abandonou", () => {
    expect(projectRejoin(FIELD[6], FIELD, 22)).toBeNull();
    expect(projectRejoin(FIELD[7], FIELD, 22)).toBeNull();
  });
});

describe("cor dos setores", () => {
  it("roxo, verde, amarelo e sem dado", () => {
    expect(sectorColor(18.9, 18.9, 18.9)).toBe("session-best");
    expect(sectorColor(19.0, 19.0, 18.9)).toBe("personal-best");
    expect(sectorColor(19.2, 19.0, 18.9)).toBe("slower");
    expect(sectorColor(null, 19.0, 18.9)).toBe("missing");
  });
});
