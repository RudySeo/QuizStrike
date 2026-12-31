"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Avatar } from "../../../components/Avatar";
import button from "../../../components/Button.module.css";
import { usePlayerSession } from "../../../components/PlayerSession";
import { ApiError, apiErrorMessage, leaveMatch } from "../../../lib/quizStrikeApi";
import { useMatchState } from "../../../lib/useMatchState";
import styles from "./page.module.css";

const avatarColors = ["indigo", "mint", "orange", "purple"] as const;
const matchLabels = { WAITING: "대기실", RUNNING: "진행 중", FINISHED: "게임 종료" };

function startNote(connected: boolean, vacantSeats: number, isHost: boolean) {
  if (!connected) return "연결이 복구되면 시작 가능 여부를 다시 확인해요.";
  if (vacantSeats > 0) return `참가자가 ${vacantSeats}명 더 필요해요.`;
  if (!isHost) return "방장이 게임을 시작할 때까지 기다려 주세요.";
  return "정원이 찼어요. 방장이 게임을 시작할 수 있어요.";
}

export function WaitingRoom({ matchId }: { matchId: string }) {
  const router = useRouter();
  const { session, setPlayer } = usePlayerSession();
  const { match, connected, error } = useMatchState(matchId, session.status === "authenticated");
  const [leaving, setLeaving] = useState(false);
  const [leaveError, setLeaveError] = useState<string | null>(null);

  const lobbyUrl = match ? `/?players=${match.maxPlayers}&quizzes=${match.quizCount}` : "/";
  const player = session.status === "authenticated" ? session.player : null;
  const waiting = match?.status === "WAITING";
  const vacantSeats = match ? Math.max(0, match.maxPlayers - match.participants.length) : 0;
  const isHost = Boolean(player && player.id === match?.hostPlayerId);
  const canStart = waiting && vacantSeats === 0 && isHost && connected && !error;

  async function leave() {
    if (leaving) return;
    setLeaving(true);
    setLeaveError(null);
    try {
      await leaveMatch(matchId);
      router.replace(lobbyUrl);
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) {
        setPlayer(null);
        router.replace("/login");
      } else if (cause instanceof ApiError && (cause.status === 404 || cause.detail === "Player does not participate in this match.")) {
        router.replace(lobbyUrl);
      } else {
        setLeaveError(apiErrorMessage(cause, "게임방에서 나가지 못했어요."));
        setLeaving(false);
      }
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
      <Link href={lobbyUrl} className={styles.back}>
        <span aria-hidden="true">←</span> 게임방 목록
      </Link>

      <div className={styles.title}>
        <div>
          <p>{match ? matchLabels[match.status] : "대기실"}</p>
          <h1>{matchId}번 게임방</h1>
        </div>
        {player && waiting && (
          <button type="button" className={`${button.button} ${button.secondary}`} disabled={leaving} onClick={() => void leave()}>
            {leaving ? "나가는 중…" : "방 나가기"}
          </button>
        )}
      </div>

      {!match || !player ? renderStatus() : (
        <>
          {(!connected || error) && (
            <p className={styles.connection} role="status">
              {error?.message ?? "실시간 연결을 다시 시도하고 있어요."}
            </p>
          )}
          {leaveError && <p role="alert" className={`error-message ${styles.connection}`}>{leaveError}</p>}
          <div className={styles.layout}>
            <section className={styles.panel} aria-labelledby="participants-title">
              <div className={styles.panelHeading}>
                <h2 id="participants-title">참가자</h2>
                <span aria-live="polite">{match.participants.length} / {match.maxPlayers}명</span>
              </div>
              <ul className={styles.participants}>
                {match.participants.map((participant) => (
                  <li key={participant.playerId}>
                    <Avatar nickname={participant.nickname} color={avatarColors[participant.playerId % avatarColors.length]} />
                    <strong>{participant.nickname}</strong>
                    {participant.playerId === player.id && <span className={styles.self}>나</span>}
                    {participant.playerId === match.hostPlayerId && <span className={styles.host}>방장</span>}
                  </li>
                ))}
                {Array.from({ length: vacantSeats }, (_, index) => (
                  <li key={`vacant-${index}`} className={styles.vacant}>
                    <span className={styles.emptyAvatar} aria-hidden="true">+</span>
                    빈 자리
                  </li>
                ))}
              </ul>
            </section>

            <section className={styles.panel} aria-labelledby="match-details-title">
              <h2 id="match-details-title">게임 설정</h2>
              <dl className={styles.details}>
                <div><dt>문제 수</dt><dd>{match.quizCount}문제</dd></div>
                <div><dt>게임 방식</dt><dd>개인전</dd></div>
                <div><dt>제한 시간</dt><dd>3분</dd></div>
              </dl>
              {waiting && (
                <>
                  <button
                    type="button"
                    className={`${button.button} ${button.primary} ${styles.start}`}
                    disabled={!canStart || leaving}
                    aria-describedby="start-note"
                    popoverTarget={canStart ? "start-preview" : undefined}
                  >
                    게임 시작
                  </button>
                  <p className={styles.note} id="start-note">{startNote(connected && !error, vacantSeats, isHost)}</p>
                  {canStart && (
                    <p id="start-preview" popover="auto" className={styles.previewNotice}>
                      플레이 화면이 연결되면 여기서 게임을 시작할 수 있어요.
                    </p>
                  )}
                </>
              )}
            </section>
          </div>
        </>
      )}
    </main>
  );
}
