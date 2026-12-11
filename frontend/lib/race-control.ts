// Tradução das mensagens da direção de prova (a OpenF1 repassa o texto oficial, em inglês e caixa alta).
// Os padrões foram levantados das mensagens reais das corridas importadas; o que não casar com nenhum
// aparece no original.

export type RaceControlTopic = "stewards" | "flag" | "safety-car" | "drs" | "track-limits" | "pit" | "session" | "info";

export interface TranslatedMessage {
  text: string;
  topic: RaceControlTopic;
}

const REASONS: [RegExp, string][] = [
  [/CAUSING A COLLISION/, "causar colisão"],
  [/LEAVING THE TRACK AND GAINING AN ADVANTAGE/, "sair da pista e ganhar vantagem"],
  [/SPEEDING IN THE PIT LANE/, "excesso de velocidade no pit lane"],
  [/FAILING TO FOLLOW RACE DIRECTORS INSTRUCTIONS/, "não seguir as instruções da direção de prova"],
  [/FAILING TO SERVE TIME PENALTY CORRECTLY/, "cumprir a punição de forma incorreta"],
  [/FORCING ANOTHER DRIVER OFF THE TRACK/, "empurrar outro piloto para fora da pista"],
  [/UNSAFE RELEASE/, "liberação insegura dos boxes"],
  [/STARTING PROCEDURE INFRINGEMENT|FALSE START/, "largada irregular"],
];

const STATUS: [RegExp, string][] = [
  [/REVIEWED NO FURTHER INVESTIGATION/, "analisado, sem investigação"],
  [/NO FURTHER ACTION/, "sem punição"],
  [/UNDER INVESTIGATION/, "sob investigação"],
  [/WILL BE INVESTIGATED AFTER THE RACE/, "será investigado após a corrida"],
  [/NOTED/, "registrado"],
];

function reason(message: string): string | null {
  const tail = message.split(" - ").slice(1).join(" - ");
  if (!tail) return null;
  return REASONS.find(([re]) => re.test(tail))?.[1] ?? tail.toLowerCase();
}

/** "CARS 1 (VER) AND 4 (NOR)" → "VER e NOR"; "CAR 1 (VER)" → "VER". */
function cars(message: string): string | null {
  const names = [...message.matchAll(/\b(\d+) \(([A-Z]{3})\)/g)].map((m) => m[2]);
  if (names.length === 0) return null;
  return names.length === 1 ? names[0] : `${names.slice(0, -1).join(", ")} e ${names[names.length - 1]}`;
}

function where(message: string): string {
  const lap = message.match(/\bLAP (\d+)\b/)?.[1];
  const turn = message.match(/\bTURN (\d+)\b/)?.[1];
  return [turn && `na curva ${turn}`, lap && `(volta ${lap})`].filter(Boolean).join(" ");
}

const FIXED: Record<string, TranslatedMessage> = {
  "TRACK CLEAR": { text: "Pista liberada", topic: "flag" },
  "CHEQUERED FLAG": { text: "Bandeira quadriculada", topic: "session" },
  "SESSION STARTED": { text: "Sessão iniciada", topic: "session" },
  "SESSION FINISHED": { text: "Sessão encerrada", topic: "session" },
  "GREEN LIGHT - PIT EXIT OPEN": { text: "Luz verde: saída dos boxes aberta", topic: "pit" },
  "PIT EXIT CLOSED": { text: "Saída dos boxes fechada", topic: "pit" },
  "PIT ENTRY CLOSED": { text: "Entrada dos boxes fechada", topic: "pit" },
  "DRS ENABLED": { text: "DRS liberado", topic: "drs" },
  "DRS DISABLED": { text: "DRS desativado", topic: "drs" },
  "SAFETY CAR DEPLOYED": { text: "Safety car na pista", topic: "safety-car" },
  "SAFETY CAR IN THIS LAP": { text: "Safety car recolhe nesta volta", topic: "safety-car" },
  "VIRTUAL SAFETY CAR DEPLOYED": { text: "Safety car virtual acionado", topic: "safety-car" },
  "VIRTUAL SAFETY CAR ENDING": { text: "Safety car virtual encerrando", topic: "safety-car" },
  "ALL PASS HOLDERS MAY ACCESS THE PIT LANE": { text: "Credenciados liberados no pit lane", topic: "info" },
  "AWNINGS MAY BE USED": { text: "Toldos liberados nos boxes", topic: "info" },
  "RED FLAG": { text: "Bandeira vermelha", topic: "flag" },
  "GREEN LIGHT": { text: "Luz verde", topic: "flag" },
};

export function translateRaceControl(original: string): TranslatedMessage {
  const message = original.trim().toUpperCase();
  const fixed = FIXED[message];
  if (fixed) return fixed;

  let m: RegExpMatchArray | null;
  if ((m = message.match(/^WAVED BLUE FLAG FOR CAR \d+ \(([A-Z]{3})\)/))) {
    return { text: `Bandeira azul para ${m[1]}`, topic: "flag" };
  }
  if ((m = message.match(/^CAR \d+ \(([A-Z]{3})\) TIME ([\d:.]+) DELETED - TRACK LIMITS AT TURN (\d+) LAP (\d+)/))) {
    return { text: `${m[1]}: tempo ${m[2]} anulado por limite de pista na curva ${m[3]} (volta ${m[4]})`, topic: "track-limits" };
  }
  if ((m = message.match(/^CAR \d+ \(([A-Z]{3})\) LAP DELETED - TRACK LIMITS AT TURN (\d+) LAP (\d+)/))) {
    return { text: `${m[1]}: volta ${m[3]} anulada por limite de pista na curva ${m[2]}`, topic: "track-limits" };
  }
  if ((m = message.match(/^(DOUBLE YELLOW|YELLOW|CLEAR) IN TRACK SECTOR (\d+)/))) {
    const flag = { "DOUBLE YELLOW": "Dupla amarela", YELLOW: "Amarela", CLEAR: "Liberado" }[m[1]];
    return { text: m[1] === "CLEAR" ? `Setor ${m[2]} liberado` : `${flag} no setor ${m[2]}`, topic: "flag" };
  }
  if ((m = message.match(/^DRS (ENABLED|DISABLED) IN ZONE (\d+)/))) {
    return { text: `DRS ${m[1] === "ENABLED" ? "liberado" : "desativado"} na zona ${m[2]}`, topic: "drs" };
  }
  if ((m = message.match(/^TRACK SURFACE SLIPPERY IN TRACK SECTOR (\d+)/))) {
    return { text: `Pista escorregadia no setor ${m[1]}`, topic: "flag" };
  }
  if ((m = message.match(/^RISK OF RAIN FOR F1 RACE IS (\d+)%/))) {
    return { text: `Risco de chuva para a corrida: ${m[1]}%`, topic: "info" };
  }
  if ((m = message.match(/^RECOVERY VEHICLE ON TRACK AT TURN (\d+)/))) {
    return { text: `Veículo de resgate na pista, curva ${m[1]}`, topic: "flag" };
  }

  const stewards = message.startsWith("FIA STEWARDS:");
  const body = message.replace(/^FIA STEWARDS:\s*/, "");
  if ((m = body.match(/^(PENALTY SERVED - )?(?:(\d+) SECOND TIME|DRIVE THROUGH|STOP AND GO) PENALTY FOR CAR \d+ \(([A-Z]{3})\)/))) {
    const kind = m[2] ? `${m[2]} s` : body.includes("DRIVE THROUGH") ? "drive-through" : "stop and go";
    const why = reason(body.replace(/^PENALTY SERVED - /, ""));
    const text = m[1]
      ? `${m[3]} cumpriu a punição (${kind})${why ? ` por ${why}` : ""}`
      : `Punição de ${kind} para ${m[3]}${why ? ` por ${why}` : ""}`;
    return { text, topic: "stewards" };
  }
  if (/INCIDENT/.test(body)) {
    const who = cars(body);
    const status = STATUS.find(([re]) => re.test(body))?.[1];
    const why = reason(body);
    const place = where(body.split(" - ")[0]);
    const subject = who ? (who.includes(" e ") ? `Incidente entre ${who}` : `Incidente com ${who}`) : "Incidente";
    const text = [`${subject}${place ? ` ${place}` : ""}`, status, why && `(${why})`].filter(Boolean).join(" ");
    return { text: text.replace(/ (sob investigação|registrado|sem punição|analisado, sem investigação|será investigado após a corrida)/, ": $1"), topic: stewards ? "stewards" : "info" };
  }
  return { text: original, topic: stewards ? "stewards" : "info" };
}
