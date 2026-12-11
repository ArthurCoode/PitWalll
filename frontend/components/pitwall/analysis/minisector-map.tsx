"use client";

import { useMemo } from "react";

import { fractionAtTime, type LocationSample, type MiniSectorWinner, type Trace } from "@/lib/telemetry";

/**
 * Traçado da volta de referência pintado por minissetor: a cor de quem foi mais rápido em cada trecho.
 * É a leitura clássica de "onde um ganha e onde o outro perde" na pista.
 */
export function MiniSectorMap({
  trace,
  locations,
  winners,
  colors,
  labels,
}: {
  trace: Trace;
  locations: LocationSample[];
  winners: MiniSectorWinner[];
  colors: { ref: string; cmp: string };
  labels: { ref: string; cmp: string };
}) {
  const geometry = useMemo(() => {
    if (locations.length < 10) return null;
    const xs = locations.map((p) => p.x);
    const ys = locations.map((p) => -p.y);
    const minX = Math.min(...xs);
    const minY = Math.min(...ys);
    const w = Math.max(...xs) - minX;
    const h = Math.max(...ys) - minY;
    const pad = Math.max(w, h) * 0.06;
    const count = winners.length;
    // Um traço por minissetor, repetindo o ponto de fronteira para os trechos se encontrarem.
    const segments: { points: string; winner: MiniSectorWinner; index: number }[] = [];
    let current: { x: number; y: number }[] = [];
    let index = 0;
    for (const p of locations) {
      const i = Math.min(count - 1, Math.floor(fractionAtTime(trace, p.t) * count));
      const point = { x: p.x, y: -p.y };
      if (i !== index && current.length > 0) {
        segments.push({ points: [...current, point].map((q) => `${q.x},${q.y}`).join(" "), winner: winners[index], index });
        current = [];
        index = i;
      }
      current.push(point);
    }
    if (current.length > 1) segments.push({ points: current.map((q) => `${q.x},${q.y}`).join(" "), winner: winners[index], index });
    return { viewBox: `${minX - pad} ${minY - pad} ${w + 2 * pad} ${h + 2 * pad}`, segments, stroke: Math.max(w, h) / 55 };
  }, [trace, locations, winners]);

  if (!geometry) {
    return <p className="py-10 text-center text-sm text-muted">Sem posições suficientes nesta volta.</p>;
  }
  const refWins = winners.filter((w) => w === "ref").length;
  const cmpWins = winners.filter((w) => w === "cmp").length;
  const even = winners.length - refWins - cmpWins;
  const colorOf = (w: MiniSectorWinner) => (w === "ref" ? colors.ref : w === "cmp" ? colors.cmp : "var(--muted)");

  return (
    <figure>
      <svg viewBox={geometry.viewBox} className="mx-auto block h-auto max-h-72 w-full" role="img" aria-label={`Minissetores: ${labels.ref} mais rápido em ${refWins}, ${labels.cmp} em ${cmpWins}`}>
        <g strokeLinecap="round" strokeLinejoin="round" fill="none">
          {geometry.segments.map((s) => (
            <polyline key={`${s.index}-bg`} points={s.points} stroke="var(--background)" strokeWidth={geometry.stroke * 1.9} />
          ))}
          {geometry.segments.map((s) => (
            <polyline key={s.index} points={s.points} stroke={colorOf(s.winner)} strokeWidth={geometry.stroke}>
              <title>{`Minissetor ${s.index + 1}: ${s.winner === "even" ? "empate" : `${s.winner === "ref" ? labels.ref : labels.cmp} mais rápido`}`}</title>
            </polyline>
          ))}
        </g>
      </svg>
      <figcaption className="mt-2 flex flex-wrap justify-center gap-x-4 gap-y-1 text-xs text-muted">
        <Legend color={colors.ref} text={`${labels.ref} mais rápido · ${refWins}`} />
        <Legend color={colors.cmp} text={`${labels.cmp} mais rápido · ${cmpWins}`} />
        {even > 0 && <Legend color="var(--muted)" text={`empate · ${even}`} />}
      </figcaption>
    </figure>
  );
}

function Legend({ color, text }: { color: string; text: string }) {
  return (
    <span className="flex items-center gap-1.5">
      <span className="h-1 w-4 rounded-full" style={{ background: color }} aria-hidden />
      {text}
    </span>
  );
}
