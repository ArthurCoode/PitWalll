const W = 120;
const H = 32;

/**
 * Minigráfico do último minuto. Linha no tom neutro e o ponto atual no destaque; a escala começa
 * em zero, para uma oscilação pequena não parecer um pico.
 */
export function Sparkline({ values }: { values: number[] }) {
  if (values.length < 2) {
    return <div className="h-8" aria-hidden />;
  }
  const max = Math.max(...values, 1);
  const x = (i: number) => (i / (values.length - 1)) * (W - 4) + 2;
  const y = (v: number) => H - 3 - (v / max) * (H - 6);
  const last = values.length - 1;
  return (
    <svg viewBox={`0 0 ${W} ${H}`} className="h-8 w-full" preserveAspectRatio="none" aria-hidden>
      <line x1={0} x2={W} y1={H - 3} y2={H - 3} stroke="var(--line)" strokeWidth={1} vectorEffect="non-scaling-stroke" />
      <polyline
        points={values.map((v, i) => `${x(i)},${y(v)}`).join(" ")}
        fill="none"
        stroke="var(--muted)"
        strokeWidth={2}
        strokeLinejoin="round"
        strokeLinecap="round"
        vectorEffect="non-scaling-stroke"
      />
      <circle cx={x(last)} cy={y(values[last])} r={3} fill="var(--accent)" stroke="var(--surface)" strokeWidth={2} vectorEffect="non-scaling-stroke" />
    </svg>
  );
}
