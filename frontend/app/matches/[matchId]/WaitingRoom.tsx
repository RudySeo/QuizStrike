import { Avatar } from "../../../components/Avatar";
import button from "../../../components/Button.module.css";
import type { MatchState } from "../../../lib/quizStrikeApi";
import styles from "./page.module.css";

const avatarColors = ["indigo", "mint", "orange", "purple"] as const;

type WaitingRoomProps = {
  match: MatchState;
  playerId: number;
  connected: boolean;
  pending: "start" | "leave" | null;
  onStart: () => void;
};

function startNote(connected: boolean, vacantSeats: number, isHost: boolean) {
  if (!connected) return "연결을 복구하는 중이에요.";
  if (vacantSeats > 0) return `시작까지 ${vacantSeats}명 더 필요해요.`;
  if (!isHost) return "방장이 시작하기를 기다리는 중이에요.";
  return "모두 모였어요. 게임을 시작할 수 있어요.";
}

export function WaitingRoom({ match, playerId, connected, pending, onStart }: WaitingRoomProps) {
  const vacantSeats = Math.max(0, match.maxPlayers - match.participants.length);
  const isHost = playerId === match.hostPlayerId;
  const canStart = vacantSeats === 0 && isHost && connected;

  return (
    <div className={styles.layout}>
      <section className={`${styles.panel} ${styles.seating}`} aria-labelledby="participants-title">
        <div className={styles.panelHeading}>
          <h2 id="participants-title">참가자</h2>
          <span aria-live="polite">{match.participants.length} / {match.maxPlayers}명</span>
        </div>
        <ul className={styles.participants}>
          {match.participants.map((participant) => (
            <li key={participant.playerId}>
              <Avatar nickname={participant.nickname} color={avatarColors[participant.playerId % avatarColors.length]} />
              <strong>{participant.nickname}</strong>
              {participant.playerId === playerId && <span className={styles.self}>나</span>}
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

      <section className={`${styles.panel} ${styles.settings}`} aria-labelledby="match-details-title">
        <h2 id="match-details-title">게임 설정</h2>
        <dl className={styles.details}>
          <div><dt>문제 수</dt><dd>{match.quizCount}문제</dd></div>
          <div><dt>게임 방식</dt><dd>개인전</dd></div>
          <div><dt>제한 시간</dt><dd>3분</dd></div>
        </dl>
        <div className={styles.startArea}>
          <p className={styles.note} id="start-note" role="status">{startNote(connected, vacantSeats, isHost)}</p>
          <button
            type="button"
            className={`${button.button} ${button.primary}`}
            disabled={!canStart || pending !== null}
            aria-describedby="start-note"
            onClick={onStart}
          >
            {pending === "start" ? "게임 시작 중…" : "게임 시작"}
          </button>
        </div>
      </section>
    </div>
  );
}
