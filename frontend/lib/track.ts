import type { Track } from "./api";

export interface TrackFrame {
  viewBox: string;
  path: string;
  /** Maior dimensão da pista, nas unidades da OpenF1: base de todas as espessuras. */
  scale: number;
  /** Linha de chegada: o primeiro ponto do traçado de referência e a direção da pista ali. */
  finish: { x: number; y: number; angle: number };
}

/**
 * Normaliza o contorno para o SVG. O eixo y da OpenF1 cresce para cima e o do SVG para baixo,
 * então y é invertido. O viewBox usa as próprias coordenadas da OpenF1 (só com margem), assim a
 * proporção da pista é mantida sem conversão de escala. A volta de referência começa na linha de
 * chegada, então o primeiro ponto marca a linha.
 */
export function frameOf(track: Track): TrackFrame {
  const xs = track.points.map((p) => p.x);
  const ys = track.points.map((p) => -p.y);
  const minX = Math.min(...xs);
  const maxX = Math.max(...xs);
  const minY = Math.min(...ys);
  const maxY = Math.max(...ys);
  const size = Math.max(maxX - minX, maxY - minY);
  const pad = size * 0.06;
  const path = track.points.map((p, i) => `${i === 0 ? "M" : "L"}${p.x} ${-p.y}`).join(" ") + " Z";
  const [a, b] = [track.points[0], track.points[Math.min(3, track.points.length - 1)]];
  return {
    viewBox: `${minX - pad} ${minY - pad} ${maxX - minX + 2 * pad} ${maxY - minY + 2 * pad}`,
    path,
    scale: size,
    finish: { x: a.x, y: -a.y, angle: (Math.atan2(-(b.y - a.y), b.x - a.x) * 180) / Math.PI },
  };
}
