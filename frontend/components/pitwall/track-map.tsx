"use client";

import { useEffect, useMemo, useRef } from "react";

import type { DriverInfo, Track } from "@/lib/api";
import { PlaybackClock, type PositionBuffer } from "@/lib/race/positions";
import { useRaceStore } from "@/lib/race/store";
import { Panel } from "./panel";

interface Frame {
  viewBox: string;
  path: string;
  scale: number;
}

/**
 * Normaliza o contorno para o SVG. O eixo y da OpenF1 cresce para cima e o do SVG para baixo,
 * então y é invertido. O viewBox usa as próprias coordenadas da OpenF1 (só com margem), assim a
 * proporção da pista é mantida sem conversão de escala.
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
  return {
    viewBox: `${minX - pad} ${minY - pad} ${maxX - minX + 2 * pad} ${maxY - minY + 2 * pad}`,
    path,
    scale: size,
  };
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
  const cars = useRef(new Map<number, SVGGElement>());

  // Laço de animação: lê o buffer e move cada carro direto no DOM, sem re-render do React.
  useEffect(() => {
    const clock = new PlaybackClock();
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
          if (p) {
            el.setAttribute("transform", `translate(${p.x} ${-p.y})`);
            el.style.display = "";
          } else {
            el.style.display = "none";
          }
        }
        buffer.prune(t);
      }
      frameId = requestAnimationFrame(loop);
    };
    frameId = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(frameId);
  }, [buffer]);

  if (!frame) {
    return (
      <div className="flex h-80 items-center justify-center rounded-lg border border-line bg-surface text-sm text-muted">
        Carregando o traçado…
      </div>
    );
  }

  const r = frame.scale / 70;
  return (
    <Panel title="Pista" meta="posição dos carros · clique num carro para analisá-lo">
    <div className="p-2">
      <svg viewBox={frame.viewBox} className="mx-auto block h-auto max-h-[420px] w-full" role="img" aria-label="Mapa da pista com a posição dos carros">
        <path d={frame.path} fill="none" stroke="var(--line)" strokeWidth={r * 2.6} strokeLinejoin="round" />
        <path d={frame.path} fill="none" stroke="var(--surface-2)" strokeWidth={r * 1.6} strokeLinejoin="round" />
        {/* O carro em foco é desenhado por último, por cima dos outros. */}
        {[...drivers]
          .sort((a, b) => Number(a.driverNumber === focus) - Number(b.driverNumber === focus))
          .map((d) => {
          const focused = focus === d.driverNumber;
          const out = retired.includes(d.driverNumber);
          const dimmed = out || (focus != null && !focused);
          const colour = d.teamColour ? `#${d.teamColour}` : "var(--muted)";
          return (
            <g
              key={d.driverNumber}
              ref={(el) => {
                if (el) cars.current.set(d.driverNumber, el);
                else cars.current.delete(d.driverNumber);
              }}
              style={{ display: "none", cursor: "pointer", opacity: out ? 0.2 : dimmed ? 0.35 : 1 }}
              onClick={() => toggleFocus(d.driverNumber)}
            >
              <title>{`${d.acronym ?? d.driverNumber} · ${d.teamName ?? ""}`}</title>
              {focused && <circle r={r * 1.9} fill="none" stroke="var(--foreground)" strokeWidth={r * 0.25} />}
              <circle r={r * (focused ? 1.35 : 1)} fill={colour} stroke="var(--background)" strokeWidth={r * 0.2} />
              <text
                textAnchor="middle"
                dominantBaseline="central"
                fontSize={r * 0.95}
                fontWeight={700}
                fill="var(--background)"
                className="pointer-events-none font-mono"
              >
                {d.driverNumber}
              </text>
              {focused && (
                <text
                  y={-r * 2.6}
                  textAnchor="middle"
                  fontSize={r * 1.3}
                  fontWeight={700}
                  fill="var(--foreground)"
                  className="pointer-events-none font-sans"
                >
                  {d.acronym}
                </text>
              )}
            </g>
          );
          })}
      </svg>
    </div>
    </Panel>
  );
}
