"use client";

import { createContext, type ReactNode, useCallback, useContext, useEffect, useState } from "react";
import { ApiError, getCurrentPlayer, type Player } from "../lib/quizStrikeApi";

type Session =
  | { status: "loading" | "guest" | "unavailable" }
  | { status: "authenticated"; player: Player };

const PlayerSessionContext = createContext<{
  session: Session;
  setPlayer: (player: Player | null) => void;
} | null>(null);

export function PlayerSession({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session>({ status: "loading" });

  useEffect(() => {
    const controller = new AbortController();
    getCurrentPlayer(controller.signal).then(
      (player) => {
        if (!controller.signal.aborted) {
          setSession((current) => current.status === "loading" ? { status: "authenticated", player } : current);
        }
      },
      (error: unknown) => {
        if (!controller.signal.aborted) {
          const status = error instanceof ApiError && error.status === 401 ? "guest" : "unavailable";
          setSession((current) => current.status === "loading" ? { status } : current);
        }
      },
    );
    return () => controller.abort();
  }, []);

  const setPlayer = useCallback((player: Player | null) => {
    setSession(player ? { status: "authenticated", player } : { status: "guest" });
  }, []);

  return (
    <PlayerSessionContext.Provider value={{ session, setPlayer }}>
      {children}
    </PlayerSessionContext.Provider>
  );
}

export function usePlayerSession() {
  const context = useContext(PlayerSessionContext);
  if (!context) throw new Error("PlayerSession provider is missing");
  return context;
}
