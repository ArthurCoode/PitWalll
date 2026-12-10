import { create } from "zustand";

import { initialRaceState, reduce, type RaceState } from "./reducer";
import type { ServerMessage } from "./types";

export type ConnectionState = "connecting" | "open" | "reconnecting" | "closed";

interface RaceStore {
  race: RaceState;
  connection: ConnectionState;
  closedReason: string | null;
  /** Aplica a mensagem; devolve true se o cliente deve pedir RESYNC. */
  receive: (message: ServerMessage) => boolean;
  setConnection: (connection: ConnectionState, reason?: string) => void;
  reset: () => void;
}

export const useRaceStore = create<RaceStore>((set, get) => ({
  race: initialRaceState,
  connection: "connecting",
  closedReason: null,
  receive: (message) => {
    const { state, resync } = reduce(get().race, message, Date.now());
    if (state !== get().race) {
      set({ race: state });
    }
    return resync;
  },
  setConnection: (connection, reason) => set({ connection, closedReason: reason ?? null }),
  reset: () => set({ race: initialRaceState, connection: "connecting", closedReason: null }),
}));
