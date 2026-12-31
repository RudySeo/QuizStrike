import Link from "next/link";
import { RoomCard } from "../components/RoomCard";
import button from "../components/Button.module.css";
import { playerOptions, previewMatches, quizOptions } from "../lib/previewMatches";
import styles from "./page.module.css";

const defaultPlayers = 4;
const defaultQuizzes = 25;

type LobbySearchParams = Promise<Record<string, string | string[] | undefined>>;

export default async function LobbyPage({ searchParams }: { searchParams: LobbySearchParams }) {
  const query = await searchParams;
  const maxPlayers = playerOptions.find((option) => String(option) === query.players) ?? defaultPlayers;
  const quizCount = quizOptions.find((option) => String(option) === query.quizzes) ?? defaultQuizzes;
  const matches = previewMatches.filter((match) => match.maxPlayers === maxPlayers && match.quizCount === quizCount);

  return (
    <main className={`page ${styles.main}`}>
      <section className={styles.hero} aria-labelledby="lobby-title">
        <div className={styles.heroContent}>
          <p className={styles.gameInfo}>실시간 개인전 <span aria-hidden="true">·</span> 3분</p>
          <h1 id="lobby-title">게임방</h1>
          <p>인원과 문제 수를 골라 참여할 게임방을 찾아보세요.</p>
        </div>
        <div className={styles.heroBoard} aria-hidden="true">
          <span /><span /><span /><span />
          <span /><span /><span /><span />
          <span /><span /><span /><span />
        </div>
      </section>

      <section className={styles.filters} aria-label="게임방 필터">
        <div className={styles.filterGroups}>
          <div className={styles.filterGroup}>
            <span>인원</span>
            <nav aria-label="최대 인원" className={styles.options}>
              {playerOptions.map((option) => (
                <Link
                  key={option}
                  href={`/?players=${option}&quizzes=${quizCount}`}
                  aria-current={option === maxPlayers ? "true" : undefined}
                >
                  {option}인
                </Link>
              ))}
            </nav>
          </div>
          <div className={styles.filterGroup}>
            <span>문제 수</span>
            <nav aria-label="문제 수" className={styles.options}>
              {quizOptions.map((option) => (
                <Link
                  key={option}
                  href={`/?players=${maxPlayers}&quizzes=${option}`}
                  aria-current={option === quizCount ? "true" : undefined}
                >
                  {option}문제
                </Link>
              ))}
            </nav>
          </div>
        </div>
      </section>

      <section className={styles.rooms} aria-labelledby="room-list-title">
        <div className={styles.roomHeading}>
          <div className={styles.roomTitle}>
            <h2 id="room-list-title">대기 중인 게임방</h2>
            <span>{matches.length}개</span>
          </div>
          <button type="button" className={button.button} disabled>+ 게임방 만들기</button>
        </div>
        {matches.length ? (
          <div className={styles.roomGrid}>
            {matches.map((match) => <RoomCard key={match.id} match={match} />)}
          </div>
        ) : (
          <p className={styles.empty}>선택한 조건에 맞는 게임방이 없어요.</p>
        )}
      </section>
    </main>
  );
}
