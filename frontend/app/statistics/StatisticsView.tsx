"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import button from "../../components/Button.module.css";
import { usePlayerSession } from "../../components/PlayerSession";
import { ApiError, difficultyLabels, getPlayerStatistics, type PlayerStatistics } from "../../lib/quizStrikeApi";
import styles from "./page.module.css";

type StatisticsResult = { statistics: PlayerStatistics } | { error: true };

function formatRate(value: number | null) {
  return value === null ? "—" : `${value.toFixed(1)}%`;
}

export function StatisticsView() {
  const { session } = usePlayerSession();

  return (
    <main className={`page ${styles.main}`}>
      <header className={styles.heading}>
        <h1>내 전적</h1>
        {session.status === "authenticated" && <p>{session.player.nickname}님의 누적 기록</p>}
      </header>
      {session.status === "authenticated" ? (
        <PlayerRecord key={session.player.id} />
      ) : session.status === "loading" ? (
        <p className={styles.message} role="status">로그인 상태를 확인하는 중이에요.</p>
      ) : session.status === "unavailable" ? (
        <div className={styles.message}>
          <p role="alert" className="error-message">로그인 상태를 확인하지 못했어요.</p>
          <button type="button" className={`${button.button} ${button.secondary}`} onClick={() => window.location.reload()}>다시 확인</button>
        </div>
      ) : (
        <div className={styles.message}>
          <p>로그인하고 내 전적을 확인해 보세요.</p>
          <Link href="/login" className={`${button.button} ${button.primary}`}>로그인</Link>
        </div>
      )}
    </main>
  );
}

function PlayerRecord() {
  const { setPlayer } = usePlayerSession();
  const [result, setResult] = useState<StatisticsResult | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    getPlayerStatistics(controller.signal).then(
      (statistics) => {
        if (!controller.signal.aborted) setResult({ statistics });
      },
      (error: unknown) => {
        if (controller.signal.aborted) return;
        if (error instanceof ApiError && error.status === 401) setPlayer(null);
        else setResult({ error: true });
      },
    );
    return () => controller.abort();
  }, [attempt, setPlayer]);

  if (!result) return <p className={styles.message} role="status">전적을 불러오는 중이에요.</p>;

  if ("error" in result) {
    return (
      <div className={styles.message}>
        <p className="error-message" role="alert">전적을 불러오지 못했어요.</p>
        <button type="button" className={`${button.button} ${button.secondary}`} onClick={() => {
          setResult(null);
          setAttempt((previous) => previous + 1);
        }}>다시 조회</button>
      </div>
    );
  }

  const { totalMatches, difficulties } = result.statistics;
  const totalCompleted = difficulties.reduce((total, difficulty) => total + difficulty.completedCount, 0);

  return (
    <>
      <dl className={styles.summary} aria-label="전적 요약">
        <div><dt>참여한 게임</dt><dd>{totalMatches.toLocaleString("ko-KR")}<span>회</span></dd></div>
        <div><dt>완료한 풀이</dt><dd>{totalCompleted.toLocaleString("ko-KR")}<span>건</span></dd></div>
      </dl>
      <section className={styles.panel} aria-labelledby="difficulty-title">
        <h2 id="difficulty-title">난이도별 풀이 기록</h2>
        <table aria-labelledby="difficulty-title">
          <thead>
            <tr><th scope="col">난이도</th><th scope="col">완료한 풀이</th><th scope="col">성공률</th><th scope="col">실패율</th></tr>
          </thead>
          <tbody>
            {difficulties.map(({ difficulty, completedCount, successRate, failureRate }) => (
              <tr key={difficulty}>
                <th scope="row">{difficultyLabels[difficulty]}</th>
                <td>{completedCount.toLocaleString("ko-KR")}건</td>
                <td>{formatRate(successRate)}</td>
                <td>{formatRate(failureRate)}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <p className={styles.note}>완료한 풀이가 없으면 성공률과 실패율을 —로 표시해요.</p>
      </section>
    </>
  );
}
