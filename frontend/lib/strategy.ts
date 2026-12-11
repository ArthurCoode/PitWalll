// Ferramentas de estratégia do muro de boxes: onde o piloto volta se parar agora e a cor dos setores.

export interface FieldCar {
  driverNumber: number;
  position: number | null;
  gapToLeader: number | null;
  lapsDown: number | null;
  retired: boolean;
}

export interface Neighbour {
  driverNumber: number;
  /** Segundos entre os dois carros depois da parada (sempre positivo). */
  gap: number;
}

export interface Rejoin {
  position: number;
  /** Posições perdidas (positivo) em relação à atual. */
  lost: number;
  /** Carro logo à frente na volta à pista, e quanto o piloto fica atrás dele. */
  ahead: Neighbour | null;
  /** Carro logo atrás, e quanto o piloto fica à frente dele. */
  behind: Neighbour | null;
}

/** Gap para o líder em segundos; o líder vem sem gap (0). Volta a menos ou sem dado: null. */
function gapOf(car: FieldCar): number | null {
  if (car.retired || car.lapsDown) return null;
  if (car.position === 1) return 0;
  return car.gapToLeader;
}

/**
 * Onde o piloto volta à pista se parar nesta volta: gap atual + perda da parada, comparado com o
 * gap dos outros carros na mesma volta do líder. É uma projeção de bandeira verde: os outros seguem
 * no ritmo atual e a parada custa a perda estimada. Carros com volta a menos ficam fora da conta.
 */
export function projectRejoin(subject: FieldCar, field: FieldCar[], pitLoss: number): Rejoin | null {
  const mine = gapOf(subject);
  if (mine == null || subject.position == null) return null;
  const projected = mine + pitLoss;
  const others = field
    .filter((c) => c.driverNumber !== subject.driverNumber)
    .map((c) => ({ car: c, gap: gapOf(c) }))
    .filter((c): c is { car: FieldCar; gap: number } => c.gap != null)
    .sort((a, b) => a.gap - b.gap);
  const before = others.filter((c) => c.gap < projected);
  const after = others.filter((c) => c.gap >= projected);
  const ahead = before.at(-1);
  const behind = after[0];
  const position = before.length + 1;
  return {
    position,
    lost: position - subject.position,
    ahead: ahead ? { driverNumber: ahead.car.driverNumber, gap: projected - ahead.gap } : null,
    behind: behind ? { driverNumber: behind.car.driverNumber, gap: behind.gap - projected } : null,
  };
}

export type SectorColor = "session-best" | "personal-best" | "slower" | "missing";

/** Roxo = melhor da corrida até aqui; verde = melhor do piloto; amarelo = mais lento que os dois. */
export function sectorColor(value: number | null, personalBest: number | null, sessionBest: number | null): SectorColor {
  if (value == null) return "missing";
  if (sessionBest != null && value <= sessionBest + 1e-9) return "session-best";
  if (personalBest != null && value <= personalBest + 1e-9) return "personal-best";
  return "slower";
}
