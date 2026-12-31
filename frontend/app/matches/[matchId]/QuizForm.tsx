import { type FormEvent, useEffect, useRef, useState } from "react";
import button from "../../../components/Button.module.css";
import type { ActiveQuiz, AnswerAttempt } from "../../../lib/quizStrikeApi";
import { difficultyLabels } from "./GameBoard";
import styles from "./GamePlay.module.css";

export type SubmitOutcome = "done" | "retry" | "rejected";

type QuizFormProps = {
  quiz: ActiveQuiz;
  seconds: number;
  busy: boolean;
  onSubmit: (attempt: AnswerAttempt) => Promise<SubmitOutcome>;
  onGiveUp: () => void;
};

export function QuizForm({ quiz, seconds, busy, onSubmit, onGiveUp }: QuizFormProps) {
  const input = useRef<HTMLInputElement>(null);
  const [answer, setAnswer] = useState("");
  const [retryAttempt, setRetryAttempt] = useState<AnswerAttempt | null>(null);
  const normalized = answer.replace(/\s/gu, "").toLowerCase();
  const disabled = busy || seconds === 0;

  useEffect(() => { input.current?.focus(); }, []);

  async function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (disabled || (!retryAttempt && !normalized)) return;
    const attempt = retryAttempt ?? { attemptNo: quiz.nextAttemptNo, answer: normalized };
    const outcome = await onSubmit(attempt);
    setRetryAttempt(outcome === "retry" ? attempt : null);
    if (outcome === "done") {
      setAnswer("");
      input.current?.focus();
    }
  }

  return (
    <section className={styles.panel} aria-labelledby="quiz-title">
      <div className={styles.panelHeading}>
        <div className={styles.quizTags}>
          <span className={styles.difficultyTag} data-difficulty={quiz.difficulty}>난이도 {difficultyLabels[quiz.difficulty]}</span>
          <span>남은 기회 {3 - quiz.wrongCount}회</span>
        </div>
        <span className={styles.quizTime} role="timer" aria-label="남은 풀이 시간">{seconds}초</span>
      </div>
      <h2 id="quiz-title" className={styles.question}>{quiz.question}</h2>
      <form method="post" onSubmit={send} className={styles.answerForm} aria-busy={busy}>
        <label htmlFor="quiz-answer">답변</label>
        <input
          id="quiz-answer"
          ref={input}
          value={answer}
          readOnly={disabled || retryAttempt !== null}
          autoComplete="off"
          placeholder="정답을 입력해 주세요"
          onChange={(event) => setAnswer(event.target.value)}
        />
        <div className={styles.formActions}>
          <button type="button" className={`${button.button} ${button.secondary}`} disabled={disabled} onClick={onGiveUp}>풀이 포기</button>
          <button type="submit" className={`${button.button} ${button.primary}`} disabled={disabled || (!retryAttempt && !normalized)}>
            {retryAttempt ? "같은 답변 다시 제출" : "답변 제출"}
          </button>
        </div>
      </form>
    </section>
  );
}
