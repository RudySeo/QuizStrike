import Link from "next/link";
import { type PreviewMatch, previewPlayers } from "../lib/previewMatches";
import { Avatar } from "./Avatar";
import button from "./Button.module.css";
import styles from "./RoomCard.module.css";

export function RoomCard({ match }: { match: PreviewMatch }) {
  const host = previewPlayers[match.hostId];
  const participantCount = match.participantIds.length;
  const isFull = participantCount === match.maxPlayers;

  return (
    <article className={styles.card}>
      <div className={styles.heading}>
        <h3>{match.id}번 게임방</h3>
        <span className={isFull ? styles.full : styles.available}>
          {isFull ? "정원 마감" : "입장 가능"}
        </span>
      </div>
      <div className={styles.host}>
        <Avatar {...host} />
        <span><span className={styles.hostLabel}>방장</span> {host.nickname}</span>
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
        {isFull ? (
          <button type="button" className={button.button} disabled>입장 마감</button>
        ) : (
          <Link
            href={`/matches/${match.id}`}
            aria-label={`${match.id}번 게임방 입장`}
            className={`${button.button} ${button.secondary}`}
          >
            입장 <span aria-hidden="true">→</span>
          </Link>
        )}
      </div>
    </article>
  );
}
