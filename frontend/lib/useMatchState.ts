import { useEffect, useState } from "react";
import { ApiError, apiErrorMessage, getMatchState, type MatchState } from "./quizStrikeApi";

const stateEvents = ["ready", "participants-changed", "match-started", "match-finished"];

export function useMatchState(matchId: string, enabled: boolean) {
  const [match, setMatch] = useState<MatchState | null>(null);
  const [connected, setConnected] = useState(false);
  const [error, setError] = useState<{ message: string; status?: number } | null>(null);

  useEffect(() => {
    if (!enabled) return;

    const controller = new AbortController();
    let stream: EventSource | undefined;
    let reconnectTimer: number | undefined;
    let retryTimer: number | undefined;
    let stopped = false;
    let streamReady = false;
    let fetching = false;
    let queued = false;

    function stop() {
      stopped = true;
      controller.abort();
      stream?.close();
      window.clearTimeout(reconnectTimer);
      window.clearTimeout(retryTimer);
    }

    async function refresh() {
      if (stopped) return;
      queued = true;
      if (fetching) return;
      fetching = true;

      // 상태를 조회하는 동안 이벤트가 오면 응답이 끝난 뒤 한 번 더 조회한다.
      while (queued && !stopped) {
        queued = false;
        try {
          const snapshot = await getMatchState(matchId, controller.signal);
          if (stopped) return;
          window.clearTimeout(retryTimer);
          retryTimer = undefined;
          setMatch(snapshot);
          setError(null);
          setConnected(streamReady);
        } catch (cause) {
          if (stopped) return;
          const status = cause instanceof ApiError ? cause.status : undefined;
          setError({ status, message: apiErrorMessage(cause, "게임방 상태를 불러오지 못했어요.") });
          if (status === 401 || status === 403 || status === 404) {
            setConnected(false);
            setMatch(null);
            stop();
          } else if (retryTimer === undefined) {
            retryTimer = window.setTimeout(() => {
              retryTimer = undefined;
              void refresh();
            }, 3000);
          }
        }
      }
      fetching = false;
    }

    function connect() {
      if (stopped) return;
      reconnectTimer = undefined;
      const source = new EventSource(`/api/matches/${matchId}/events`);
      stream = source;
      for (const event of stateEvents) {
        source.addEventListener(event, () => {
          if (stopped) return;
          if (event === "ready") streamReady = true;
          void refresh();
        });
      }
      source.onerror = () => {
        if (stopped) return;
        streamReady = false;
        setConnected(false);
        void refresh();
        if (source.readyState === EventSource.CLOSED && reconnectTimer === undefined) {
          reconnectTimer = window.setTimeout(connect, 3000);
        }
      };
    }

    connect();
    void refresh();
    return stop;
  }, [matchId, enabled]);

  return { match, connected, error };
}
