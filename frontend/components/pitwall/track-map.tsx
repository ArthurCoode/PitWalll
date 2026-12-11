"use client";

import { useEffect, useMemo, useRef, useState } from "react";

import type { DriverInfo, Track } from "@/lib/api";
import { teamColor } from "@/lib/colors";
import { PlaybackClock, type PositionBuffer } from "@/lib/race/positions";
import { useRaceStore } from "@/lib/race/store";
import { Panel } from "./panel";

interface Frame {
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
function frameOf(track: Track): Frame {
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

/** Diferença entre dois ângulos no caminho mais curto (-180 a 180). */
function angleDelta(from: number, to: number): number {
  return ((((to - from) % 360) + 540) % 360) - 180;
}

/**
 * Carro de fórmula genérico visto de cima, apontando para +x, em unidades de 10 de comprimento.
 * Desenho próprio e estilizado (sem reproduzir nenhum carro real): a cor da equipe vai na
 * carroceria e na asa dianteira.
 */
function CarShape({ color }: { color: string }) {
  return (
    <>
      <ellipse cx={-0.2} cy={0.5} rx={5.3} ry={2.6} fill="#000" opacity={0.35} />
      {/* pneus */}
      <rect x={-4.5} y={-2.45} width={1.7} height={0.95} rx={0.3} fill="#0d0f12" />
      <rect x={-4.5} y={1.5} width={1.7} height={0.95} rx={0.3} fill="#0d0f12" />
      <rect x={2.1} y={-2.25} width={1.4} height={0.85} rx={0.3} fill="#0d0f12" />
      <rect x={2.1} y={1.4} width={1.4} height={0.85} rx={0.3} fill="#0d0f12" />
      {/* suspensão */}
      <path d="M-3.6 -1.5 L-2.6 -0.8 M-3.6 1.5 L-2.6 0.8 M2.8 -1.4 L1.7 -0.5 M2.8 1.4 L1.7 0.5" stroke="#0d0f12" strokeWidth={0.25} />
      {/* asa traseira */}
      <rect x={-5.1} y={-1.95} width={0.85} height={3.9} rx={0.2} fill="#15181c" />
      <rect x={-5.1} y={-1.95} width={0.3} height={3.9} rx={0.1} fill={color} />
      {/* carroceria */}
      <path
        d="M-4.4 -0.95 L-1.6 -1.05 L-0.9 -1.65 L1.1 -1.55 L1.8 -0.7 L4.1 -0.32 L4.7 0 L4.1 0.32 L1.8 0.7 L1.1 1.55 L-0.9 1.65 L-1.6 1.05 L-4.4 0.95 Z"
        fill={color}
        stroke="#000"
        strokeOpacity={0.45}
        strokeWidth={0.15}
      />
      {/* faixa da tampa do motor */}
      <rect x={-3.9} y={-0.16} width={3.6} height={0.32} rx={0.16} fill="#fff" opacity={0.28} />
      {/* asa dianteira */}
      <rect x={4.35} y={-2.15} width={0.7} height={4.3} rx={0.2} fill={color} stroke="#000" strokeOpacity={0.45} strokeWidth={0.12} />
      {/* cockpit e halo */}
      <ellipse cx={0.35} cy={0} rx={0.95} ry={0.5} fill="#0b0d10" />
      <path d="M1.25 0 A0.95 0.55 0 0 0 -0.5 -0.45 M1.25 0 A0.95 0.55 0 0 1 -0.5 0.45" fill="none" stroke="#2a3038" strokeWidth={0.22} />
    </>
  );
}

export function TrackMap({
  track,
  drivers,
  buffer,
  retired,
}: {
  track: Track | null;
  drivers: DriverInfo[];
  buffer: PositionBuffer;
  retired: number[];
}) {
  const frame = useMemo(() => (track ? frameOf(track) : null), [track]);
  const focus = useRaceStore((s) => s.focus);
  const toggleFocus = useRaceStore((s) => s.toggleFocus);
  const [labels, setLabels] = useState(true);
  // Grupo externo: posição (sem rotação, para a sigla ficar legível). Grupo interno: direção do carro.
  const cars = useRef(new Map<number, SVGGElement>());
  const bodies = useRef(new Map<number, SVGGElement>());

  // Laço de animação: lê o buffer e move cada carro direto no DOM, sem re-render do React.
  useEffect(() => {
    const clock = new PlaybackClock();
    const headings = new Map<number, number>();
    let previous = performance.now();
    let frameId = 0;
    const loop = (now: number) => {
      const dt = Math.min(now - previous, 250);
      previous = now;
      const replay = useRaceStore.getState().race.replay;
      const t = clock.advance(dt, buffer.latest(), replay?.speed ?? 1, replay?.playing ?? false);
      if (t != null) {
        for (const [n, el] of cars.current) {
          const p = buffer.positionAt(n, t);
          if (!p) {
            el.style.display = "none";
            continue;
          }
          el.setAttribute("transform", `translate(${p.x} ${-p.y})`);
          el.style.display = "";
          const target = buffer.headingAt(n, t);
          if (target != null) {
            // Suaviza a rotação (o caminho mais curto), para o carro não tremer entre amostras.
            const current = headings.get(n);
            const next = current == null ? target : current + angleDelta(current, target) * Math.min(1, dt / 120);
            headings.set(n, next);
            bodies.current.get(n)?.setAttribute("transform", `rotate(${next.toFixed(1)})`);
          }
        }
        buffer.prune(t);
      }
      frameId = requestAnimationFrame(loop);
    };
    frameId = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(frameId);
  }, [buffer]);

  const toggle = (
    <button
      type="button"
      aria-pressed={labels}
      onClick={() => setLabels((v) => !v)}
      className="rounded-md border border-line px-2 py-0.5 text-[11px] text-muted transition-colors hover:text-foreground aria-pressed:bg-surface-3 aria-pressed:text-foreground"
    >
      Siglas
    </button>
  );

  if (!frame) {
    return (
      <Panel title="Pista">
        <div className="flex h-80 items-center justify-center text-sm text-muted">Carregando o traçado…</div>
      </Panel>
    );
  }

  const r = frame.scale / 70;
  const width = r * 2.4; // largura do asfalto
  const car = r * 0.42; // escala do carro (10 unidades de comprimento)
  const cells = 6;
  const cell = width / cells;

  return (
    <Panel title="Pista" meta="clique num carro para analisá-lo" actions={toggle}>
      <div className="p-2">
        <svg viewBox={frame.viewBox} className="mx-auto block h-auto max-h-[440px] w-full" role="img" aria-label="Mapa da pista com a posição dos carros">
          <defs>
            <pattern id="checker" width={cell * 2} height={cell * 2} patternUnits="userSpaceOnUse">
              <rect width={cell * 2} height={cell * 2} fill="#e6e8eb" />
              <rect width={cell} height={cell} fill="#0b0d10" />
              <rect x={cell} y={cell} width={cell} height={cell} fill="#0b0d10" />
            </pattern>
          </defs>
          {/* área de escape, borda branca e asfalto */}
          <path d={frame.path} fill="none" stroke="#10151a" strokeWidth={width * 2.1} strokeLinejoin="round" />
          <path d={frame.path} fill="none" stroke="#c9cfd6" strokeOpacity={0.45} strokeWidth={width + r * 0.35} strokeLinejoin="round" />
          <path d={frame.path} fill="none" stroke="#262c33" strokeWidth={width} strokeLinejoin="round" />
          <path d={frame.path} fill="none" stroke="#3a424c" strokeOpacity={0.5} strokeWidth={r * 0.12} strokeDasharray={`${r * 1.2} ${r * 1.6}`} strokeLinejoin="round" />
          {/* linha de chegada */}
          <g transform={`translate(${frame.finish.x} ${frame.finish.y}) rotate(${frame.finish.angle})`}>
            <rect x={-cell} y={-width / 2} width={cell * 2} height={width} fill="url(#checker)" />
          </g>
          {/* O carro em foco é desenhado por último, por cima dos outros. */}
          {[...drivers]
            .sort((a, b) => Number(a.driverNumber === focus) - Number(b.driverNumber === focus))
            .map((d) => {
              const focused = focus === d.driverNumber;
              const out = retired.includes(d.driverNumber);
              const dimmed = out || (focus != null && !focused);
              const colour = teamColor(d);
              const scale = focused ? car * 1.25 : car;
              return (
                <g
                  key={d.driverNumber}
                  ref={(el) => {
                    if (el) cars.current.set(d.driverNumber, el);
                    else cars.current.delete(d.driverNumber);
                  }}
                  style={{ display: "none", cursor: "pointer", opacity: out ? 0.2 : dimmed ? 0.4 : 1, transition: "opacity 200ms" }}
                  onClick={() => toggleFocus(d.driverNumber)}
                >
                  <title>{`${d.acronym ?? d.driverNumber} · ${d.teamName ?? ""}`}</title>
                  {/* alvo de clique maior que o carro */}
                  <circle r={r * 2.4} fill="transparent" />
                  {focused && <circle r={r * 3.2} fill="none" stroke="var(--foreground)" strokeOpacity={0.8} strokeWidth={r * 0.18} />}
                  <g
                    ref={(el) => {
                      if (el) bodies.current.set(d.driverNumber, el);
                      else bodies.current.delete(d.driverNumber);
                    }}
                  >
                    <g transform={`scale(${scale})`}>
                      <CarShape color={colour} />
                    </g>
                  </g>
                  {(labels || focused) && (
                    <g transform={`translate(0 ${-r * 3.1})`} className="pointer-events-none">
                      <rect x={-r * 1.9} y={-r * 0.75} width={r * 3.8} height={r * 1.5} rx={r * 0.3} fill="#0b0d10" fillOpacity={0.85} />
                      <rect x={-r * 1.9} y={-r * 0.75} width={r * 0.32} height={r * 1.5} fill={colour} />
                      <text x={r * 0.15} textAnchor="middle" dominantBaseline="central" fontSize={r * 1.05} fontWeight={700} fill="#e6e8eb" className="font-mono">
                        {d.acronym ?? d.driverNumber}
                      </text>
                    </g>
                  )}
                </g>
              );
            })}
        </svg>
      </div>
    </Panel>
  );
}
