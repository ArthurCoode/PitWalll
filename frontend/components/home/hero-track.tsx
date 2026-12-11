import { backendUrl, type Track } from "@/lib/api";
import { frameOf } from "@/lib/track";

/** Corrida usada na ilustração da landing (Interlagos 2025). */
const HERO_SESSION = 9869;

async function loadTrack(): Promise<Track | null> {
  try {
    const response = await fetch(`${backendUrl()}/api/sessions/${HERO_SESSION}/track`);
    return response.ok ? ((await response.json()) as Track) : null;
  } catch {
    return null;
  }
}

/**
 * Traçado real de uma pista, vindo do próprio backend, com três pontos dando a volta. Sem o backend
 * (ou sem a corrida importada) fica só o quadro vazio: a landing continua de pé.
 */
export async function HeroTrack() {
  const track = await loadTrack();
  const frame = track && track.points.length > 3 ? frameOf(track) : null;

  return (
    <figure className="relative aspect-[4/3] overflow-hidden rounded-xl border border-line bg-surface">
      <div
        aria-hidden
        className="absolute inset-0 opacity-40 [background-image:linear-gradient(var(--line)_1px,transparent_1px),linear-gradient(90deg,var(--line)_1px,transparent_1px)] [background-size:32px_32px]"
      />
      {frame && (
        <svg viewBox={frame.viewBox} className="absolute inset-0 h-full w-full p-6" role="img" aria-label="Traçado de Interlagos">
          <path d={frame.path} fill="none" stroke="var(--surface-3)" strokeWidth={frame.scale * 0.03} strokeLinejoin="round" />
          <path
            d={frame.path}
            pathLength={1}
            className="track-draw"
            fill="none"
            stroke="var(--line-strong)"
            strokeWidth={frame.scale * 0.006}
            strokeLinejoin="round"
          />
          {[
            { color: "var(--accent)", delay: "0s" },
            { color: "var(--tyre-medium)", delay: "-0.6s" },
            { color: "var(--session-best)", delay: "-1.3s" },
          ].map((car) => (
            <circle key={car.color} className="hero-car" r={frame.scale * 0.016} fill={car.color}>
              <animateMotion dur="14s" begin={car.delay} repeatCount="indefinite" path={frame.path} />
            </circle>
          ))}
        </svg>
      )}
      <figcaption className="absolute bottom-3 left-4 font-mono text-xs uppercase tracking-wider text-muted">
        Interlagos · traçado real da OpenF1
      </figcaption>
    </figure>
  );
}
