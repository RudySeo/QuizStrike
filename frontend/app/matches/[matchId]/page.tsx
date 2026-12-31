import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { Avatar } from "../../../components/Avatar";
import button from "../../../components/Button.module.css";
import { previewMatches, previewPlayers } from "../../../lib/previewMatches";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "대기실" };
export const dynamicParams = false;

export function generateStaticParams() {
  return previewMatches.map(({ id }) => ({ matchId: id }));
}

export default async function WaitingRoomPage({ params }: { params: Promise<{ matchId: string }> }) {
  const { matchId } = await params;
  const match = previewMatches.find(({ id }) => id === matchId);
  if (!match) notFound();

  const vacantSeats = match.maxPlayers - match.participantIds.length;
  const isHost = match.viewerId === match.hostId;
  const canStart = vacantSeats === 0 && isHost;
  const lobbyUrl = `/?players=${match.maxPlayers}&quizzes=${match.quizCount}`;

  return (
    <main className={`page ${styles.main}`}>
      <Link href={lobbyUrl} className={styles.back}>
        <span aria-hidden="true">←</span> 게임방 목록
      </Link>

      <div className={styles.title}>
        <p>대기실</p>
        <h1>{match.id}번 게임방</h1>
      </div>

      <div className={styles.layout}>
        <section className={styles.panel} aria-labelledby="participants-title">
          <div className={styles.panelHeading}>
            <h2 id="participants-title">참가자</h2>
            <span>{match.participantIds.length} / {match.maxPlayers}명</span>
          </div>
          <ul className={styles.participants}>
            {match.participantIds.map((playerId) => {
              const player = previewPlayers[playerId];
              return (
                <li key={playerId}>
                  <Avatar {...player} />
                  <strong>{player.nickname}</strong>
                  {playerId === match.viewerId && <span className={styles.self}>나</span>}
                  {playerId === match.hostId && <span className={styles.host}>방장</span>}
                </li>
              );
            })}
            {Array.from({ length: vacantSeats }, (_, index) => (
              <li key={index} className={styles.vacant}>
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
          <button
            type="button"
            className={`${button.button} ${button.primary} ${styles.start}`}
            disabled={!canStart}
            aria-describedby="start-note"
            popoverTarget={canStart ? "start-preview" : undefined}
          >
            게임 시작
          </button>
          <p className={styles.note} id="start-note">
            {vacantSeats > 0
              ? `참가자가 ${vacantSeats}명 더 필요해요.`
              : isHost ? "정원이 찼어요. 방장이 게임을 시작할 수 있어요." : "방장이 게임을 시작할 때까지 기다려 주세요."}
          </p>
          {canStart && (
            <p id="start-preview" popover="auto" className={styles.previewNotice}>
              미리보기에서는 게임 시작 화면의 상태를 확인할 수 있어요.
            </p>
          )}
        </section>
      </div>
    </main>
  );
}
