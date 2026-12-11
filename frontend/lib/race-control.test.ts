import { describe, expect, it } from "vitest";

import { translateRaceControl } from "./race-control";

describe("direção de prova em português", () => {
  it.each([
    ["WAVED BLUE FLAG FOR CAR 43 (COL) TIMED AT 14:22:05", "Bandeira azul para COL"],
    ["CAR 22 (TSU) TIME 1:14.512 DELETED - TRACK LIMITS AT TURN 12 LAP 34 15:02:11", "TSU: tempo 1:14.512 anulado por limite de pista na curva 12 (volta 34)"],
    ["CAR 18 (STR) LAP DELETED - TRACK LIMITS AT TURN 4 LAP 7 14:10:00", "STR: volta 7 anulada por limite de pista na curva 4"],
    ["DOUBLE YELLOW IN TRACK SECTOR 7", "Dupla amarela no setor 7"],
    ["CLEAR IN TRACK SECTOR 7", "Setor 7 liberado"],
    ["DRS DISABLED IN ZONE 2", "DRS desativado na zona 2"],
    ["VIRTUAL SAFETY CAR DEPLOYED", "Safety car virtual acionado"],
    ["RISK OF RAIN FOR F1 RACE IS 40%", "Risco de chuva para a corrida: 40%"],
    ["FIA STEWARDS: 5 SECOND TIME PENALTY FOR CAR 12 (ANT) - CAUSING A COLLISION", "Punição de 5 s para ANT por causar colisão"],
    ["FIA STEWARDS: PENALTY SERVED - 5 SECOND TIME PENALTY FOR CAR 12 (ANT) - CAUSING A COLLISION", "ANT cumpriu a punição (5 s) por causar colisão"],
    ["FIA STEWARDS: DRIVE THROUGH PENALTY FOR CAR 10 (GAS) - SPEEDING IN THE PIT LANE", "Punição de drive-through para GAS por excesso de velocidade no pit lane"],
    [
      "FIA STEWARDS: TURN 1 INCIDENT INVOLVING CARS 12 (ANT) AND 81 (PIA) UNDER INVESTIGATION - CAUSING A COLLISION",
      "Incidente entre ANT e PIA na curva 1: sob investigação (causar colisão)",
    ],
    [
      "LAP 3 TURN 4 INCIDENT INVOLVING CAR 5 (BOR) NOTED - LEAVING THE TRACK AND GAINING AN ADVANTAGE",
      "Incidente com BOR na curva 4 (volta 3): registrado (sair da pista e ganhar vantagem)",
    ],
  ])("%s", (message, expected) => {
    expect(translateRaceControl(message).text).toBe(expected);
  });

  it("classifica o assunto e mantém o original quando não conhece o padrão", () => {
    expect(translateRaceControl("FIA STEWARDS: 5 SECOND TIME PENALTY FOR CAR 12 (ANT) - CAUSING A COLLISION").topic).toBe("stewards");
    expect(translateRaceControl("DRS ENABLED").topic).toBe("drs");
    expect(translateRaceControl("SOMETHING NEW HAPPENED")).toEqual({ text: "SOMETHING NEW HAPPENED", topic: "info" });
  });
});
