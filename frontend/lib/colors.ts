import type { DriverInfo } from "@/lib/api";

export const TYRES: Record<string, { letter: string; color: string; name: string }> = {
  SOFT: { letter: "S", color: "var(--tyre-soft)", name: "Macio" },
  MEDIUM: { letter: "M", color: "var(--tyre-medium)", name: "Médio" },
  HARD: { letter: "H", color: "var(--tyre-hard)", name: "Duro" },
  INTERMEDIATE: { letter: "I", color: "var(--tyre-inter)", name: "Intermediário" },
  WET: { letter: "W", color: "var(--tyre-wet)", name: "Chuva" },
};

export function teamColor(info: DriverInfo | undefined): string {
  return info?.teamColour ? `#${info.teamColour}` : "#8a929c";
}

function rgb(hex: string): [number, number, number] {
  const h = hex.replace("#", "");
  return [0, 2, 4].map((i) => parseInt(h.slice(i, i + 2), 16)) as [number, number, number];
}

function distance(a: string, b: string): number {
  const [r1, g1, b1] = rgb(a);
  const [r2, g2, b2] = rgb(b);
  return Math.hypot(r1 - r2, g1 - g2, b1 - b2);
}

/**
 * Cores das duas voltas comparadas: a de cada equipe, como nas transmissões. Se ficarem parecidas
 * (mesma equipe, ou equipes de tons próximos), a comparada passa para branco ou azul, e a
 * legenda com a sigla garante que a identidade não depende só da cor.
 */
export function comparisonColors(ref: string, cmp: string): [string, string] {
  // O verde-água (destaque) fica reservado para a linha do delta.
  const candidates = [cmp, "#e6e8eb", "#60a5fa", "#f5a524"];
  return [ref, candidates.find((c) => distance(c, ref) > 110) ?? "#e6e8eb"];
}
