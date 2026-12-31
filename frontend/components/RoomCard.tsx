import type { MatchSummary } from "../lib/quizStrikeApi";
import button from "./Button.module.css";
import styles from "./RoomCard.module.css";

type RoomCardProps = {
  match: MatchSummary;
  canReenter: boolean;
  disabled: boolean;
  joining: boolean;
  onJoin: (matchId: number) => Promise<void>;
};

export function RoomCard({ match, canReenter, disabled, joining, onJoin }: RoomCardProps) {
  const { participantCount } = match;
  const isFull = participantCount === match.maxPlayers;
  const action = isFull ? "기존 참가자 재입장" : "입장";

  return (
    <article className={styles.card}>
      <div className={styles.heading}>
        <h3>{match.id}번 게임방</h3>
        <span className={isFull ? styles.full : styles.available}>
          {isFull ? "정원 마감" : "입장 가능"}
        </span>
      </div>
      <div className={styles.capacity}>
        <span>참가 인원</span>
        <strong>{participantCount} / {match.maxPlayers}명</strong>
      </div>
      <div className={styles.track} aria-hidden="true">
        <span style={{ width: `${(participantCount / match.maxPlayers) * 100}%` }} />
      </div>
      <div className={styles.footer}>
        <span>{match.quizCount}문제</span>
        <button
          type="button"
          className={`${button.button} ${button.secondary}`}
          aria-label={`${match.id}번 게임방 ${isFull && !canReenter ? "입장 마감" : action}`}
          disabled={disabled || (isFull && !canReenter)}
          onClick={() => void onJoin(match.id)}
        >
          {joining ? "입장 중…" : isFull && !canReenter ? "입장 마감" : action}
        </button>
      </div>
    </article>
  );
}
