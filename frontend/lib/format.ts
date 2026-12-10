/** 72.418 → "1:12.418" */
export function lapTime(seconds: number | null | undefined): string {
  if (seconds == null) return "—";
  const minutes = Math.floor(seconds / 60);
  const rest = seconds - minutes * 60;
  return minutes > 0 ? `${minutes}:${rest.toFixed(3).padStart(6, "0")}` : rest.toFixed(3);
}

/** Diferença em segundos: "+8.212"; volta(s) atrás: "+1 V". */
export function gap(seconds: number | null | undefined, lapsDown?: number | null): string {
  if (lapsDown) return `+${lapsDown} V`;
  if (seconds == null) return "—";
  return `+${seconds.toFixed(3)}`;
}

/** Hora do relógio da corrida em UTC: "17:45:15". */
export function clock(iso: string | null | undefined): string {
  if (!iso) return "--:--:--";
  return new Date(iso).toISOString().slice(11, 19);
}
