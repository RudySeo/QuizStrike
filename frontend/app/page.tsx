import Link from "next/link";
import { playerOptions, quizOptions } from "../lib/quizStrikeApi";
import { LobbyRooms } from "./LobbyRooms";
import styles from "./page.module.css";

const defaultPlayers = 4;
const defaultQuizzes = 25;

type LobbySearchParams = Promise<Record<string, string | string[] | undefined>>;

export default async function LobbyPage({ searchParams }: { searchParams: LobbySearchParams }) {
  const query = await searchParams;
  const selectedPlayers = playerOptions.find((option) => String(option) === query.players);
  const selectedQuizzes = quizOptions.find((option) => String(option) === query.quizzes);
  const showAll = query.view === "all" || (selectedPlayers === undefined && selectedQuizzes === undefined);
  const maxPlayers = selectedPlayers ?? defaultPlayers;
  const quizCount = selectedQuizzes ?? defaultQuizzes;

  return (
    <main className={`page ${styles.main}`}>
      <header className={styles.hero}>
        <h1>게임방</h1>
        <p>실시간 개인전 <span aria-hidden="true">·</span> 3분</p>
      </header>

      <LobbyRooms maxPlayers={maxPlayers} quizCount={quizCount} showAll={showAll}>
        <section className={styles.filters} aria-label="게임방 필터">
          <div className={styles.filterGroups}>
            <div className={styles.filterGroup}>
              <span>인원</span>
              <nav aria-label="최대 인원" className={styles.options}>
                {playerOptions.map((option) => (
                  <Link
                    key={option}
                    href={`/?players=${option}&quizzes=${quizCount}`}
                    aria-current={!showAll && option === maxPlayers ? "true" : undefined}
                  >
                    {option}인
                  </Link>
                ))}
              </nav>
            </div>
            <div className={styles.filterGroup}>
              <span>문제 수</span>
              <nav aria-label="문제 수 및 전체 대기방" className={styles.options}>
                <Link
                  className={styles.allRooms}
                  href={`/?players=${maxPlayers}&quizzes=${quizCount}&view=all`}
                  aria-current={showAll ? "true" : undefined}
                >
                  전체 대기방
                </Link>
                {quizOptions.map((option) => (
                  <Link
                    key={option}
                    href={`/?players=${maxPlayers}&quizzes=${option}`}
                    aria-current={!showAll && option === quizCount ? "true" : undefined}
                  >
                    {option}문제
                  </Link>
                ))}
              </nav>
            </div>
          </div>
        </section>
      </LobbyRooms>
    </main>
  );
}
