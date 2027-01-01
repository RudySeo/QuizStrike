import { useEffect, useState } from "react";
import type { ReactNode } from "react";
import { ApiError, apiErrorMessage, giveUpQuiz, selectQuiz, submitAnswer, type AnswerAttempt, type MatchState, type QuizResultType } from "../../../lib/quizStrikeApi";
import { GameBoard } from "./GameBoard";
import { QuizForm, type SubmitOutcome } from "./QuizForm";
import styles from "./GamePlay.module.css";

type GamePlayProps = {
  matchId: string;
  match: MatchState;
  receivedAt: number;
  playerId: number;
  refresh: () => Promise<void>;
  onAuthenticationRequired: () => void;
};

const finishedQuizMessages: Record<Exclude<QuizResultType, "SOLVING" | "BEST" | "GOOD">, string> = {
  WRONG_LIMIT: "세 번 모두 오답이에요. 다른 문제를 선택해 주세요.",
  TIMEOUT: "풀이 시간이 끝났어요.",
  GIVE_UP: "이번 문제를 포기했어요. 보드에서 다른 문제를 선택해 주세요.",
};

function displayedTime(seconds: number) {
  return `${String(Math.floor(seconds / 60)).padStart(2, "0")}:${String(seconds % 60).padStart(2, "0")}`;
}

export function GamePlay({ matchId, match, receivedAt, playerId, refresh, onAuthenticationRequired }: GamePlayProps) {
  const [now, setNow] = useState(() => performance.now());
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<{ text: string; error: boolean } | null>(null);
  const { activeQuiz } = match;
  const matchDeadline = receivedAt + match.remainingMillis;
  // 서버의 두 마감 간격을 사용해 브라우저 시계 오차가 두 타이머에 영향을 주지 않게 한다.
  const quizDeadline = activeQuiz && match.endsAt
    ? matchDeadline + Date.parse(activeQuiz.expiresAt) - Date.parse(match.endsAt)
    : matchDeadline;
  const secondsRemaining = Math.max(0, Math.ceil((matchDeadline - Math.max(now, receivedAt)) / 1000));
  const quizSeconds = Math.max(0, Math.ceil((quizDeadline - Math.max(now, receivedAt)) / 1000));
  const finishedWaiting = secondsRemaining === 0;
  const atDeadline = finishedWaiting || (activeQuiz !== null && quizSeconds === 0);

  useEffect(() => {
    const timer = window.setInterval(() => setNow(performance.now()), 250);
    return () => window.clearInterval(timer);
  }, []);

  useEffect(() => {
    if (!atDeadline) return;
    void refresh();
    const timer = window.setInterval(() => void refresh(), 1000);
    return () => window.clearInterval(timer);
  }, [atDeadline, refresh]);

  async function perform(action: () => Promise<string | undefined>, fallback: string): Promise<SubmitOutcome> {
    if (busy) return "rejected";
    setBusy(true);
    setNotice(null);
    try {
      const text = await action();
      if (text) setNotice({ text, error: false });
      return "done";
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) onAuthenticationRequired();
      setNotice({ text: apiErrorMessage(cause, fallback), error: true });
      return !(cause instanceof ApiError) || cause.status >= 500 ? "retry" : "rejected";
    } finally {
      await refresh();
      setBusy(false);
    }
  }

  function select(matchQuizId: number) {
    if (activeQuiz || performance.now() >= matchDeadline) return;
    void perform(async () => {
      await selectQuiz(matchId, matchQuizId);
      return undefined;
    }, "문제를 선택하지 못했어요.");
  }

  function submit(attempt: AnswerAttempt): Promise<SubmitOutcome> {
    if (!activeQuiz || performance.now() >= quizDeadline) return Promise.resolve("rejected");
    return perform(async () => {
      const result = await submitAnswer(matchId, activeQuiz.quizResultId, attempt);
      if (result.resultType === "BEST" || result.resultType === "GOOD") {
        return `${result.resultType} · +${result.earnedScore}점`;
      }
      return result.resultType === "SOLVING"
        ? `오답이에요. ${3 - result.wrongCount}회 더 답할 수 있어요.`
        : finishedQuizMessages[result.resultType];
    }, "답변 결과를 확인하지 못했어요.");
  }

  function giveUp() {
    if (!activeQuiz || performance.now() >= quizDeadline) return;
    void perform(async () => {
      const result = await giveUpQuiz(matchId, activeQuiz.quizResultId);
      return finishedQuizMessages[result.resultType];
    }, "풀이를 포기하지 못했어요.");
  }

  return (
    <>
      <div className={styles.gameHeading}>
        <p>{match.quizCount}문제 · 개인전</p>
        <div className={styles.matchTime}>
          <span>게임 남은 시간</span>
          <strong role="timer" aria-label="게임 남은 시간">{displayedTime(secondsRemaining)}</strong>
        </div>
      </div>
      {finishedWaiting ? (
        <p className={styles.notice} role="status">제출 시간이 끝났어요. 최종 점수를 집계하고 있어요.</p>
      ) : notice && (
        <p className={notice.error ? `${styles.notice} error-message` : styles.notice} role={notice.error ? "alert" : "status"}>{notice.text}</p>
      )}
      <div className={styles.layout}>
        <div className={styles.playArea}>
          {activeQuiz && (
            <QuizForm
              key={activeQuiz.quizResultId}
              quiz={activeQuiz}
              seconds={quizSeconds}
              busy={busy || finishedWaiting}
              onSubmit={submit}
              onGiveUp={giveUp}
            />
          )}
          <GameBoard board={match.board} quizCount={match.quizCount} blocked={busy || Boolean(activeQuiz) || finishedWaiting} onSelect={select} />
        </div>
        <ScorePanel title="누적 점수">
          {[...match.participants].sort((first, second) => second.score - first.score).map((participant) => (
            <ScoreRow key={participant.playerId} nickname={participant.nickname} score={participant.score} isMe={participant.playerId === playerId} />
          ))}
        </ScorePanel>
      </div>
    </>
  );
}

function ScorePanel({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className={styles.panel} aria-labelledby="scores-title">
      <h2 id="scores-title">{title}</h2>
      <ol className={styles.scores}>{children}</ol>
    </section>
  );
}

function ScoreRow({ nickname, score, isMe, rank }: { nickname: string; score: number; isMe: boolean; rank?: number }) {
  return (
    <li className={styles.scoreRow} data-first={rank === 1 ? "" : undefined}>
      {rank !== undefined && <span className={styles.rank}>{rank}위</span>}
      <strong className={styles.scoreName}>{nickname}</strong>
      {isMe && <span className={styles.self}>나</span>}
      <span className={styles.score}>{score}점</span>
    </li>
  );
}

export function MatchResults({ rankings, playerId }: { rankings: NonNullable<MatchState["rankings"]>; playerId: number }) {
  return (
    <ScorePanel title="최종 순위">
      {rankings.map((entry) => (
        <ScoreRow key={entry.playerId} nickname={entry.nickname} score={entry.score} rank={entry.rank} isMe={entry.playerId === playerId} />
      ))}
    </ScorePanel>
  );
}
