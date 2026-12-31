"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import button from "../../../components/Button.module.css";
import { usePlayerSession } from "../../../components/PlayerSession";
import { ApiError, apiErrorMessage, leaveMatch, startMatch } from "../../../lib/quizStrikeApi";
import { useMatchState } from "../../../lib/useMatchState";
import { GamePlay, MatchResults } from "./GamePlay";
import { WaitingRoom } from "./WaitingRoom";
import styles from "./page.module.css";

const matchLabels = { WAITING: "대기실", RUNNING: "진행 중", FINISHED: "게임 종료" };

export function MatchRoom({ matchId }: { matchId: string }) {
  const router = useRouter();
  const { session, setPlayer } = usePlayerSession();
  const { snapshot, connected, error, refresh } = useMatchState(matchId, session.status === "authenticated");
  const [pending, setPending] = useState<"start" | "leave" | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const match = snapshot?.match;
  const lobbyUrl = match ? `/?players=${match.maxPlayers}&quizzes=${match.quizCount}` : "/";
  const player = session.status === "authenticated" ? session.player : null;
  const waiting = match?.status === "WAITING";

  function sendToLogin() {
    setPlayer(null);
    router.replace("/login");
  }

  async function leave() {
    if (pending) return;
    setPending("leave");
    setActionError(null);
    try {
      await leaveMatch(matchId);
      router.replace(lobbyUrl);
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) {
        sendToLogin();
      } else if (cause instanceof ApiError && (cause.status === 404 || cause.detail === "Player does not participate in this match.")) {
        router.replace(lobbyUrl);
      } else {
        setActionError(apiErrorMessage(cause, "게임방에서 나가지 못했어요."));
        await refresh();
        setPending(null);
      }
    }
  }

  async function start() {
    if (pending) return;
    setPending("start");
    setActionError(null);
    try {
      await startMatch(matchId);
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) sendToLogin();
      else setActionError(apiErrorMessage(cause, "게임을 시작하지 못했어요."));
    } finally {
      await refresh();
      setPending(null);
    }
  }

  function renderStatus() {
    if (session.status === "guest" || error?.status === 401) {
      return <p className={styles.panel}>게임방을 보려면 <Link className={styles.signIn} href="/login">로그인</Link>해 주세요.</p>;
    }
    if (session.status === "unavailable") {
      return (
        <div className={styles.panel}>
          <p role="alert" className="error-message">로그인 상태를 확인하지 못했어요.</p>
          <button type="button" className={`${button.button} ${button.secondary} ${styles.retry}`} onClick={() => window.location.reload()}>다시 연결</button>
        </div>
      );
    }
    return error
      ? <p role="alert" className={`${styles.panel} error-message`}>{error.message}</p>
      : <p role="status" className={styles.panel}>게임방 상태를 불러오는 중이에요.</p>;
  }

  return (
    <main className={`page ${styles.main}`}>
      {match?.status !== "RUNNING" && (
        <Link href={lobbyUrl} className={styles.back}>
          <span aria-hidden="true">←</span> 게임방 목록
        </Link>
      )}
      <div className={styles.title}>
        <div>
          <p>{match ? matchLabels[match.status] : "게임방"}</p>
          <h1>{matchId}번 게임방</h1>
        </div>
        {player && waiting && (
          <button type="button" className={`${button.button} ${button.secondary}`} disabled={pending !== null} onClick={() => void leave()}>
            {pending === "leave" ? "나가는 중…" : "방 나가기"}
          </button>
        )}
      </div>

      {!snapshot || !player ? renderStatus() : (
        <>
          {snapshot.match.status !== "FINISHED" && (!connected || error) && (
            <p className={styles.connection} role="status">
              {error?.message ?? "실시간 연결을 다시 시도하고 있어요."}
            </p>
          )}
          {snapshot.match.status === "WAITING" && (
            <>
              {actionError && <p role="alert" className={`error-message ${styles.connection}`}>{actionError}</p>}
              <WaitingRoom match={snapshot.match} playerId={player.id} connected={connected && !error} pending={pending} onStart={() => void start()} />
            </>
          )}
          {snapshot.match.status === "RUNNING" && (
            <GamePlay matchId={matchId} match={snapshot.match} receivedAt={snapshot.receivedAt} playerId={player.id} refresh={refresh} onAuthenticationRequired={sendToLogin} />
          )}
          {snapshot.match.status === "FINISHED" && snapshot.match.rankings && (
            <MatchResults rankings={snapshot.match.rankings} playerId={player.id} />
          )}
        </>
      )}
    </main>
  );
}
